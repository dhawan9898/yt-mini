package com.nexusstream.app.data

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.nexusstream.app.model.MediaContentType
import com.nexusstream.app.model.MediaItemModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

/** Watch URL for a live YouTube item (ids are YouTube video ids). */
val MediaItemModel.watchUrl: String get() = "https://www.youtube.com/watch?v=$id"

/** How a subscribed channel notifies you about new uploads (the channel "bell"). */
enum class NotifyLevel { NONE, PERSONALIZED, ALL }

/**
 * A playlist. Items keep the order they were added in. [remoteId] is the YouTube playlist id once
 * the playlist exists on the signed-in account (edits are then mirrored there).
 */
data class Playlist(
    val id: String,
    val name: String,
    val items: List<MediaItemModel>,
    val remoteId: String = "",
    /** YouTube visibility of an account playlist: "PUBLIC", "UNLISTED" or "PRIVATE" (empty: on this device only). */
    val privacy: String = ""
)

/**
 * Small on-device library: saved items, play history and finished downloads,
 * persisted in SharedPreferences. Call [init] once at app start.
 */
object LibraryRepository {
    private const val PREFS = "nexus_library"
    /**
     * Blobs (watch places, unfinished downloads...) are saved every few seconds while playing. In the
     * library's own file each save rewrote the whole library, and Android makes the main thread wait
     * for that when the app stops.
     */
    private const val BLOB_PREFS = "nexus_blobs"
    private const val MAX_HISTORY = 300

    private var prefs: android.content.SharedPreferences? = null
    private var blobPrefs: android.content.SharedPreferences? = null

    private val _saved = MutableStateFlow<List<MediaItemModel>>(emptyList())
    val saved: StateFlow<List<MediaItemModel>> = _saved.asStateFlow()

    private val _history = MutableStateFlow<List<MediaItemModel>>(emptyList())
    val history: StateFlow<List<MediaItemModel>> = _history.asStateFlow()

    private val _downloads = MutableStateFlow<List<MediaItemModel>>(emptyList())
    val downloads: StateFlow<List<MediaItemModel>> = _downloads.asStateFlow()

    /** A followed channel (stored locally; there is no account sign-in). */
    data class ChannelSub(
        val name: String,
        val avatarUrl: String,
        val channelUrl: String = "",
        /** When the user last opened this channel; newer uploads show a "new" dot. */
        val lastSeenMs: Long = 0L,
        val notifyLevel: NotifyLevel = NotifyLevel.PERSONALIZED,
        /** Publish time of the newest upload already notified about. */
        val lastNotifiedMs: Long = 0L
    )

    private val repoScope = CoroutineScope(Dispatchers.IO + SupervisorJob() + SafeCoroutines.handler("LibraryRepository"))

    /**
     * Saves run one at a time, in the order they were made. On the shared pool two quick changes
     * could finish in the wrong order and leave the older list on disk, losing the newer change.
     * They use commit(): Android makes the main thread wait for unfinished apply() writes whenever
     * the app or its service stops, which froze the app for a moment with a large library.
     */
    @kotlin.OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val saveScope = CoroutineScope(Dispatchers.IO.limitedParallelism(1) + SupervisorJob() + SafeCoroutines.handler("LibrarySave"))

    /** Account changes also go out in order: like then unlike must not reach YouTube as unlike then like. */
    @kotlin.OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val accountScope = CoroutineScope(Dispatchers.IO.limitedParallelism(1) + SupervisorJob() + SafeCoroutines.handler("AccountSync"))

    private val _subscriptions = MutableStateFlow<List<ChannelSub>>(emptyList())
    val subscriptions: StateFlow<List<ChannelSub>> = _subscriptions.asStateFlow()

    fun isSubscribed(name: String): Boolean = _subscriptions.value.any { it.name == name }

    fun toggleSubscribe(name: String, avatarUrl: String, channelUrl: String = "") {
        val willSub = !isSubscribed(name)
        _subscriptions.value = if (!willSub) {
            _subscriptions.value.filter { it.name != name }
        } else {
            _subscriptions.value + ChannelSub(name, avatarUrl, channelUrl, lastSeenMs = System.currentTimeMillis())
        }
        persistSubscriptions()
        val url = channelUrl.ifEmpty { _subscriptions.value.firstOrNull { it.name == name }?.channelUrl.orEmpty() }
        remote("Couldn't ${if (willSub) "subscribe to" else "unsubscribe from"} $name on your account", key = "sub:$name", undo = {
            _subscriptions.value = if (willSub) _subscriptions.value.filter { it.name != name }
            else _subscriptions.value + ChannelSub(name, avatarUrl, channelUrl, lastSeenMs = System.currentTimeMillis())
            persistSubscriptions()
        }) {
            val id = AccountApi.channelId(url) ?: error("unknown channel")
            AccountApi.subscribe(id, willSub)
        }
    }

    // ---- account write-back ----

    private val _syncErrors = MutableSharedFlow<String>(extraBufferCapacity = 8)
    /** Messages for account changes YouTube refused; the local change has already been undone. */
    val syncErrors: SharedFlow<String> = _syncErrors

    /** Counts sign-outs, so work started for one session never writes into the next. */
    private val accountSession = java.util.concurrent.atomic.AtomicInteger()
    /** Changes made here so far, and those not yet answered by YouTube (see [pullAccount]). */
    private val accountEdits = java.util.concurrent.atomic.AtomicInteger()
    private val accountEditsPending = java.util.concurrent.atomic.AtomicInteger()

    private val mutationGenerations = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /**
     * Mirrors a library change to the signed-in account in the background. When the request
     * fails, [undo] restores the local state and [failMessage] is shown.
     * When [key] is supplied, stale rollbacks are discarded if newer operations have been issued.
     */
    private fun remote(failMessage: String, key: String? = null, undo: () -> Unit = {}, block: () -> Unit) {
        if (!GoogleAccount.isSignedIn()) return
        val expectedGen = if (key != null) {
            mutationGenerations.compute(key) { _, current -> (current ?: 0L) + 1L }!!
        } else 0L
        val identity = GoogleAccount.identity.value
        val session = accountSession.get()
        accountEdits.incrementAndGet()
        accountEditsPending.incrementAndGet()
        accountScope.launch {
            val ok = try {
                // Signed out or switched channel while this waited: it belongs to the old account.
                if (accountSession.get() != session || GoogleAccount.identity.value != identity) return@launch
                runCatching(block).onFailure { android.util.Log.w("AccountSync", failMessage, it) }.isSuccess
            } finally {
                accountEditsPending.decrementAndGet()
            }
            if (!ok) {
                // On the main thread, where every other library change happens, so the rollback
                // can't race a tap and drop it.
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    if (accountSession.get() == session && (key == null || mutationGenerations[key] == expectedGen)) {
                        undo()
                        _syncErrors.tryEmit(failMessage)
                    }
                }
            }
        }
    }

    /**
     * What an "Undo" button runs. It does nothing once someone signed in, out or switched channel:
     * the change belonged to the library that was open then.
     */
    private fun undoable(restore: () -> Unit): () -> Unit {
        val session = accountSession.get()
        val identity = GoogleAccount.identity.value
        return { if (accountSession.get() == session && GoogleAccount.identity.value == identity) restore() }
    }

    /** Clears the "new" dot for a channel. */
    fun markSeen(name: String) {
        if (!isSubscribed(name)) return
        _subscriptions.value = _subscriptions.value.map {
            if (it.name == name) it.copy(lastSeenMs = System.currentTimeMillis()) else it
        }
        persistSubscriptions()
    }

    /** Synchronizes channel subscriptions from Google Account InnerTube data. */
    fun syncGoogleSubscriptions(list: List<ChannelSub>) {
        if (list.isEmpty()) return
        // The account's list is the truth (channels unsubscribed on the website disappear here
        // too); per-channel settings kept on this device carry over.
        val local = _subscriptions.value.associateBy { it.name }
        // Channels new to this device start from now: otherwise the first upload check after
        // signing in sent one notification for every channel the account follows.
        val now = System.currentTimeMillis()
        _subscriptions.value = list.map { sub ->
            val existing = local[sub.name] ?: return@map if (sub.lastSeenMs == 0L) sub.copy(lastSeenMs = now) else sub
            existing.copy(
                avatarUrl = sub.avatarUrl.ifEmpty { existing.avatarUrl },
                channelUrl = sub.channelUrl.ifEmpty { existing.channelUrl }
            )
        }
        persistSubscriptions()
    }

    /** Synchronizes subscriptions derived from feed items. */
    fun syncSubscriptionsFromFeed(items: List<MediaItemModel>) {
        if (items.isEmpty()) return
        val currentMap = _subscriptions.value.associateBy { it.name }.toMutableMap()
        for (item in items) {
            val name = item.artistOrChannel
            if (name.isBlank()) continue
            val existing = currentMap[name]
            if (existing == null) {
                currentMap[name] = ChannelSub(
                    name = name,
                    avatarUrl = item.channelAvatarUrl,
                    channelUrl = item.channelUrl,
                    lastSeenMs = System.currentTimeMillis()
                )
            } else if (existing.avatarUrl.isEmpty() && item.channelAvatarUrl.isNotEmpty()) {
                currentMap[name] = existing.copy(avatarUrl = item.channelAvatarUrl, channelUrl = item.channelUrl.ifEmpty { existing.channelUrl })
            }
        }
        _subscriptions.value = currentMap.values.toList()
        persistSubscriptions()
    }

    private fun subscriptionsToJson(list: List<ChannelSub>): JSONArray = JSONArray(list.map {
        JSONObject()
            .put("name", it.name).put("avatar", it.avatarUrl)
            .put("url", it.channelUrl).put("seen", it.lastSeenMs)
            .put("level", it.notifyLevel.name).put("notified", it.lastNotifiedMs)
    })

    private fun subscriptionsFromJson(json: String?): List<ChannelSub> = runCatching {
        val arr = JSONArray(json ?: "[]")
        (0 until arr.length()).mapNotNull { index -> runCatching {
            val it = arr.getJSONObject(index)
            ChannelSub(
                name = it.getString("name"),
                avatarUrl = it.optString("avatar"),
                channelUrl = it.optString("url"),
                lastSeenMs = it.optLong("seen"),
                notifyLevel = runCatching { NotifyLevel.valueOf(it.optString("level")) }
                    .getOrDefault(NotifyLevel.PERSONALIZED),
                lastNotifiedMs = it.optLong("notified")
            )
        }.getOrNull() }
    }.getOrDefault(emptyList())

    private fun persistSubscriptions() {
        val store = prefs ?: return
        val subs = _subscriptions.value
        saveScope.launch {
            store.edit().putString("subscriptions", subscriptionsToJson(subs).toString()).commit()
        }
    }

    fun setNotifyLevel(name: String, level: NotifyLevel) {
        val sub = _subscriptions.value.firstOrNull { it.name == name } ?: return
        val previous = sub.notifyLevel
        _subscriptions.value = _subscriptions.value.map { if (it.name == name) it.copy(notifyLevel = level) else it }
        persistSubscriptions()
        remote("Couldn't change notifications for $name on your account", undo = {
            _subscriptions.value = _subscriptions.value.map { if (it.name == name) it.copy(notifyLevel = previous) else it }
            persistSubscriptions()
        }) {
            AccountApi.setNotifications(AccountApi.channelId(sub.channelUrl) ?: error("unknown channel"), level)
        }
    }

    /** Remembers that uploads up to [publishedAtMs] were notified, so they are not repeated. */
    fun markNotified(name: String, publishedAtMs: Long) {
        _subscriptions.update { subs ->
            subs.map { if (it.name == name && publishedAtMs > it.lastNotifiedMs) it.copy(lastNotifiedMs = publishedAtMs) else it }
        }
        persistSubscriptions()
    }

    // ---- notification settings, reminders and inbox ----
    private val _notificationsEnabled = MutableStateFlow(true)
    val notificationsEnabled: StateFlow<Boolean> = _notificationsEnabled.asStateFlow()

    fun setNotificationsEnabled(enabled: Boolean) {
        _notificationsEnabled.value = enabled
        prefs?.edit()?.putBoolean("notifications_enabled", enabled)?.apply()
    }

    /** "Take a break" reminder after this many minutes of continuous playback; 0 = off. */
    private val _breakMinutes = MutableStateFlow(0)
    val breakMinutes: StateFlow<Int> = _breakMinutes.asStateFlow()

    fun setBreakMinutes(minutes: Int) {
        _breakMinutes.value = minutes
        prefs?.edit()?.putInt("break_minutes", minutes)?.apply()
    }

    /** Bedtime reminder as minutes after midnight; -1 = off. */
    private val _bedtimeMinute = MutableStateFlow(-1)
    val bedtimeMinute: StateFlow<Int> = _bedtimeMinute.asStateFlow()

    fun setBedtimeMinute(minuteOfDay: Int) {
        _bedtimeMinute.value = minuteOfDay
        prefs?.edit()?.putInt("bedtime_minute", minuteOfDay)?.apply()
    }

    private val _inbox = MutableStateFlow<List<MediaItemModel>>(emptyList())
    /** Videos from new-upload notifications, newest first. */
    val inbox: StateFlow<List<MediaItemModel>> = _inbox.asStateFlow()

    private val _inboxSeenAtMs = MutableStateFlow(0L)
    val inboxSeenAtMs: StateFlow<Long> = _inboxSeenAtMs.asStateFlow()

    fun addToInbox(items: List<MediaItemModel>) {
        if (items.isEmpty()) return
        _inbox.update { inbox ->
            val known = inbox.map { it.id }.toSet()
            (items.filter { it.id !in known } + inbox).sortedByDescending { it.publishedAtMs }.take(50)
        }
        persist("inbox", _inbox.value)
    }

    /** Clears the unread badge (inbox entries published up to now count as seen). */
    fun markInboxSeen() {
        val now = System.currentTimeMillis()
        _inboxSeenAtMs.value = now
        prefs?.edit()?.putLong("inbox_seen", now)?.apply()
    }

    fun clearInbox() {
        _inbox.value = emptyList()
        persist("inbox", _inbox.value)
    }

    // ---- search history ----
    private val _searchHistory = MutableStateFlow<List<String>>(emptyList())
    val searchHistory: StateFlow<List<String>> = _searchHistory.asStateFlow()

    fun addSearch(query: String) {
        val q = query.trim()
        if (q.isEmpty() || GoogleAccount.incognito.value) return
        _searchHistory.value = (listOf(q) + _searchHistory.value.filter { !it.equals(q, ignoreCase = true) }).take(15)
        persistStrings("search_history", _searchHistory.value)
    }

    fun removeSearch(query: String) {
        _searchHistory.value = _searchHistory.value.filter { it != query }
        persistStrings("search_history", _searchHistory.value)
    }

    fun clearSearchHistory() {
        _searchHistory.value = emptyList()
        persistStrings("search_history", emptyList())
    }

    // ---- "Not interested" / "Don't recommend channel" ----
    data class Hidden(val videoIds: Set<String> = emptySet(), val channels: Set<String> = emptySet())

    private val _hidden = MutableStateFlow(Hidden())
    val hidden: StateFlow<Hidden> = _hidden.asStateFlow()

    /** Long enough for "Undo" to be tapped before YouTube hears about it: feedback can't be taken back. */
    private const val FEEDBACK_DELAY_MS = 8_000L

    /** Feedback not sent yet, on disk too: the app can be closed before its time comes. */
    private val unsentFeedback = MutableStateFlow<Set<String>>(emptySet())
    /** What was still unsent when the app was last closed. */
    @Volatile private var leftFeedback: List<String> = emptyList()

    private fun forgetFeedback(token: String) {
        if (token !in unsentFeedback.value) return
        unsentFeedback.update { it - token }
        persistStrings("unsent_feedback", unsentFeedback.value.toList())
    }

    /** Once per app start: sends the feedback a closed app left behind, with one try each. */
    private fun sendLeftFeedback() {
        val tokens = leftFeedback
        leftFeedback = emptyList()
        for (token in tokens) {
            runCatching { AccountApi.feedback(token) }
            forgetFeedback(token)
        }
    }

    /** Sends feedback to the account a little later, unless it was undone ([stillWanted]) by then. */
    private fun feedbackLater(token: String, failMessage: String, stillWanted: () -> Boolean) {
        if (!GoogleAccount.isSignedIn()) return
        unsentFeedback.update { it + token }
        persistStrings("unsent_feedback", unsentFeedback.value.toList())
        val send = undoable {
            if (stillWanted()) remote(failMessage) { AccountApi.feedback(token) }
        }
        accountScope.launch {
            kotlinx.coroutines.delay(FEEDBACK_DELAY_MS)
            kotlinx.coroutines.withContext(Dispatchers.Main) { send() }
            forgetFeedback(token)
        }
    }

    /**
     * "Not interested": hidden here, and sent to the account so recommendations learn.
     * Returns what undoes it.
     */
    fun hideVideo(id: String): () -> Unit {
        _hidden.value = _hidden.value.copy(videoIds = _hidden.value.videoIds + id)
        persistStrings("hidden_videos", _hidden.value.videoIds.toList())
        InnerTube.feedbackFor(id)?.notInterested?.let { token ->
            feedbackLater(token, "Couldn't tell YouTube you're not interested") { id in _hidden.value.videoIds }
        }
        return {
            InnerTube.feedbackFor(id)?.notInterested?.let(::forgetFeedback)
            _hidden.value = _hidden.value.copy(videoIds = _hidden.value.videoIds - id)
            persistStrings("hidden_videos", _hidden.value.videoIds.toList())
        }
    }

    /**
     * "Don't recommend channel"; [videoId] is the video whose menu it was picked from.
     * Returns what undoes it.
     */
    fun hideChannel(name: String, videoId: String? = null): () -> Unit {
        _hidden.value = _hidden.value.copy(channels = _hidden.value.channels + name)
        persistStrings("hidden_channels", _hidden.value.channels.toList())
        videoId?.let(InnerTube::feedbackFor)?.dontRecommendChannel?.let { token ->
            feedbackLater(token, "Couldn't tell YouTube to stop recommending $name") { name in _hidden.value.channels }
        }
        return {
            videoId?.let(InnerTube::feedbackFor)?.dontRecommendChannel?.let(::forgetFeedback)
            _hidden.value = _hidden.value.copy(channels = _hidden.value.channels - name)
            persistStrings("hidden_channels", _hidden.value.channels.toList())
        }
    }

    /** Undoes every "Not interested" / "Don't recommend channel". */
    fun resetHidden() {
        _hidden.value = Hidden()
        persistStrings("hidden_videos", emptyList())
        persistStrings("hidden_channels", emptyList())
    }

    private fun persistStrings(key: String, values: List<String>) {
        saveScope.launch {
            prefs?.edit()?.putString(key, JSONArray(values).toString())?.commit()
        }
    }

    private fun readStrings(json: String?): List<String> = runCatching {
        val arr = JSONArray(json ?: "[]")
        (0 until arr.length()).map { arr.getString(it) }
    }.getOrDefault(emptyList())

    // ---- playlists ----
    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()

    fun createPlaylist(name: String, items: List<MediaItemModel> = emptyList()): Playlist {
        val playlist = Playlist(java.util.UUID.randomUUID().toString(), name.trim().ifEmpty { "New playlist" }, items)
        _playlists.value = _playlists.value + playlist
        persistPlaylists()
        remote("Couldn't create \"${playlist.name}\" on your account; it is saved on this device") {
            val remoteId = AccountApi.createPlaylist(playlist.name, items.map { it.id })
            updatePlaylist(playlist.id) { it.copy(remoteId = remoteId, privacy = "PRIVATE") }
        }
        return playlist
    }

    fun renamePlaylist(id: String, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val old = _playlists.value.firstOrNull { it.id == id } ?: return
        updatePlaylist(id) { it.copy(name = trimmed) }
        if (old.remoteId.isNotEmpty()) remote("Couldn't rename the playlist on your account", undo = {
            updatePlaylist(id) { it.copy(name = old.name) }
        }) { AccountApi.rename(old.remoteId, trimmed) }
    }

    /** Changes who can see an account playlist (Public / Unlisted / Private), mirrored to YouTube. */
    fun setPlaylistPrivacy(id: String, privacy: String) {
        val old = _playlists.value.firstOrNull { it.id == id } ?: return
        if (old.remoteId.isEmpty() || privacy !in PLAYLIST_PRIVACY || privacy == old.privacy) return
        updatePlaylist(id) { it.copy(privacy = privacy) }
        remote("Couldn't change who can see \"${old.name}\"", key = "privacy:$id", undo = {
            updatePlaylist(id) { it.copy(privacy = old.privacy) }
        }) { AccountApi.setPrivacy(old.remoteId, privacy) }
    }

    val PLAYLIST_PRIVACY = listOf("PUBLIC", "UNLISTED", "PRIVATE")

    fun deletePlaylist(id: String) {
        val old = _playlists.value.firstOrNull { it.id == id } ?: return
        _playlists.value = _playlists.value.filter { it.id != id }
        persistPlaylists()
        if (old.remoteId.isNotEmpty()) remote("Couldn't delete \"${old.name}\" from your account", undo = {
            _playlists.value = _playlists.value + old
            persistPlaylists()
        }) { AccountApi.deletePlaylist(old.remoteId) }
    }

    private fun remoteIdOf(playlistId: String): String =
        _playlists.value.firstOrNull { it.id == playlistId }?.remoteId.orEmpty()

    fun isInPlaylist(playlistId: String, itemId: String): Boolean =
        _playlists.value.firstOrNull { it.id == playlistId }?.items?.any { it.id == itemId } == true

    /** [current] with [id] put back the way it was in [before]; everything else stays as it is now. */
    internal fun restoreItem(current: List<MediaItemModel>, before: List<MediaItemModel>, id: String): List<MediaItemModel> {
        val others = current.filter { it.id != id }
        val index = before.indexOfFirst { it.id == id }
        if (index < 0) return others
        val at = index.coerceAtMost(others.size)
        return others.take(at) + before[index] + others.drop(at)
    }

    /** Adds the item to the end of the playlist, or removes it if it is already there. */
    fun togglePlaylistItem(playlistId: String, item: MediaItemModel) {
        val before = _playlists.value.firstOrNull { it.id == playlistId } ?: return
        val adding = before.items.none { it.id == item.id }
        updatePlaylist(playlistId) { playlist ->
            if (!adding) {
                playlist.copy(items = playlist.items.filter { it.id != item.id })
            } else {
                playlist.copy(items = playlist.items + item)
            }
        }
        remote("Couldn't update \"${before.name}\" on your account", key = "pl:$playlistId:${item.id}", undo = {
            updatePlaylist(playlistId) { it.copy(items = restoreItem(it.items, before.items, item.id)) }
        }) {
            // Read now, not when tapped: a playlist made a moment ago gets its YouTube id first.
            val remoteId = remoteIdOf(playlistId)
            if (remoteId.isEmpty()) return@remote
            if (adding) AccountApi.addVideo(remoteId, item.id) else AccountApi.removeVideo(remoteId, item.id)
        }
    }

    /**
     * Removes the video and returns what puts it back in its place. A playlist can hold a video
     * more than once: only its [copy] (0 = the first) goes.
     */
    fun removeFromPlaylist(playlistId: String, itemId: String, copy: Int = 0): () -> Unit {
        val before = _playlists.value.firstOrNull { it.id == playlistId } ?: return {}
        val copies = before.items.indices.filter { before.items[it].id == itemId }
        val at = copies.getOrNull(copy) ?: return {}
        val item = before.items[at]
        fun putBack() = updatePlaylist(playlistId) { playlist ->
            val i = at.coerceAtMost(playlist.items.size)
            playlist.copy(items = playlist.items.take(i) + item + playlist.items.drop(i))
        }
        updatePlaylist(playlistId) { it.copy(items = it.items.filterIndexed { i, _ -> i != at }) }
        val failMessage = "Couldn't update \"${before.name}\" on your account"
        val key = "pl:$playlistId:$itemId"
        remote(failMessage, key = key, undo = { putBack() }) {
            val remoteId = remoteIdOf(playlistId)
            if (remoteId.isEmpty()) return@remote
            if (copies.size == 1) AccountApi.removeVideo(remoteId, itemId)
            else AccountApi.removeEntry(
                remoteId,
                AccountApi.playlistEntries(remoteId).filter { it.item.id == itemId }.getOrNull(copy)?.setVideoId
                    ?.takeIf { it.isNotEmpty() } ?: error("entry not found")
            )
        }
        return undoable {
            putBack()
            val items = _playlists.value.firstOrNull { it.id == playlistId }?.items.orEmpty()
            val index = at.coerceAtMost(items.lastIndex)
            remote(failMessage, key = key, undo = {
                updatePlaylist(playlistId) { playlist ->
                    val i = playlist.items.indices.filter { playlist.items[it].id == itemId }.minByOrNull { kotlin.math.abs(it - at) }
                    playlist.copy(items = playlist.items.filterIndexed { j, _ -> j != i })
                }
            }) {
                val remoteId = remoteIdOf(playlistId)
                if (remoteId.isEmpty()) return@remote
                AccountApi.addVideo(remoteId, itemId)
                // YouTube adds at the end. The video being back matters more than its place there.
                if (index != items.lastIndex) runCatching { moveOnAccount(remoteId, items, index, copy = null) }
            }
        }
    }

    /** Moves the item at [from] to position [to] (both clamped to the list). */
    fun movePlaylistItem(playlistId: String, from: Int, to: Int) {
        val before = _playlists.value.firstOrNull { it.id == playlistId }?.items.orEmpty()
        val copy = before.take(from.coerceAtLeast(0)).count { it.id == before.getOrNull(from)?.id }
        updatePlaylist(playlistId) { playlist ->
            if (from !in playlist.items.indices) return@updatePlaylist playlist
            val items = playlist.items.toMutableList()
            val moved = items.removeAt(from)
            items.add(to.coerceIn(0, items.size), moved)
            playlist.copy(items = items)
        }
        val after = _playlists.value.firstOrNull { it.id == playlistId } ?: return
        if (after.remoteId.isEmpty() || from !in after.items.indices) return
        val index = to.coerceIn(0, after.items.size - 1)
        remote("Couldn't reorder \"${after.name}\" on your account") { moveOnAccount(after.remoteId, after.items, index, copy) }
    }

    /**
     * Puts the video at [index] of [order] in the same place on the account. [copy] says which of
     * several copies it is there now (null = the last). Entries are addressed by setVideoId, which
     * only the playlist page tells us.
     */
    private fun moveOnAccount(remoteId: String, order: List<MediaItemModel>, index: Int, copy: Int?) {
        val entries = AccountApi.playlistEntries(remoteId)
        val (moved, predecessor) = accountMove(entries.map { it.item.id }, order.map { it.id }, index, copy) ?: error("entry not found")
        AccountApi.moveEntry(remoteId, entries[moved].setVideoId, predecessor?.let { entries[it].setVideoId })
    }

    /** Which of the [account]'s entries to move, and after which one (null = to the top); null when it isn't there. */
    internal fun accountMove(account: List<String>, order: List<String>, index: Int, copy: Int?): Pair<Int, Int?>? {
        val copies = account.indices.filter { account[it] == order[index] }
        val moved = (if (copy == null) copies.lastOrNull() else copies.getOrNull(copy)) ?: return null
        val before = order.getOrNull(index - 1) ?: return moved to null
        val nth = order.take(index).count { it == before } - 1
        return moved to account.indices.filter { it != moved && account[it] == before }.getOrNull(nth)
    }

    private fun updatePlaylist(id: String, change: (Playlist) -> Playlist) {
        _playlists.update { list -> list.map { if (it.id == id) change(it) else it } }
        persistPlaylists()
    }

    private fun persistPlaylists() {
        val store = prefs ?: return
        val current = _playlists.value
        saveScope.launch {
            val json = JSONArray(current.map { playlist ->
                JSONObject()
                    .put("id", playlist.id)
                    .put("name", playlist.name)
                    .put("remote", playlist.remoteId)
                    .put("privacy", playlist.privacy)
                    .put("items", JSONArray(playlist.items.map(::toJson)))
            })
            store.edit().putString("playlists", json.toString()).commit()
        }
    }

    private fun readPlaylists(json: String?): List<Playlist> = runCatching {
        val arr = JSONArray(json ?: "[]")
        (0 until arr.length()).mapNotNull { index -> runCatching {
            val o = arr.getJSONObject(index)
            Playlist(o.getString("id"), o.getString("name"), read(o.getJSONArray("items").toString()), o.optString("remote"), o.optString("privacy"))
        }.getOrNull() }
    }.getOrDefault(emptyList())

    // ---- clips ----
    /** A part of a video ([startMs]..[endMs]) saved on this device; it plays on a loop and shares as a timestamped link. */
    data class Clip(val id: String, val item: MediaItemModel, val startMs: Long, val endMs: Long, val title: String, val createdAtMs: Long)

    private val _clips = MutableStateFlow<List<Clip>>(emptyList())
    val clips: StateFlow<List<Clip>> = _clips.asStateFlow()

    fun addClip(item: MediaItemModel, startMs: Long, endMs: Long, title: String): Clip {
        val clip = Clip(
            id = "clip_${System.currentTimeMillis()}",
            item = item,
            startMs = startMs.coerceAtLeast(0L),
            endMs = endMs.coerceAtLeast(startMs + 1_000L),
            title = title.ifBlank { item.title },
            createdAtMs = System.currentTimeMillis()
        )
        _clips.value = listOf(clip) + _clips.value
        persistClips()
        return clip
    }

    /** Deletes the clip and returns what puts it back in its place. */
    fun removeClip(id: String): () -> Unit {
        val at = _clips.value.indexOfFirst { it.id == id }
        val clip = _clips.value.getOrNull(at) ?: return {}
        _clips.value = _clips.value.filter { it.id != id }
        persistClips()
        return {
            _clips.value = _clips.value.toMutableList().apply { add(at.coerceAtMost(size), clip) }
            persistClips()
        }
    }

    internal fun clipsToJson(list: List<Clip>): String = JSONArray(list.map { c ->
        JSONObject().put("id", c.id).put("item", toJson(c.item)).put("start", c.startMs).put("end", c.endMs)
            .put("title", c.title).put("at", c.createdAtMs)
    }).toString()

    internal fun clipsFromJson(json: String?): List<Clip> = runCatching {
        val arr = JSONArray(json ?: "[]")
        (0 until arr.length()).mapNotNull { i -> runCatching {
            val o = arr.getJSONObject(i)
            read(JSONArray().put(o.getJSONObject("item")).toString()).firstOrNull()?.let { item ->
                Clip(o.getString("id"), item, o.optLong("start"), o.optLong("end"), o.optString("title"), o.optLong("at"))
            }
        }.getOrNull() }
    }.getOrDefault(emptyList())

    private fun persistClips() {
        val current = _clips.value
        saveScope.launch { prefs?.edit()?.putString("clips", clipsToJson(current))?.commit() }
    }

    // ---- YT Music Speed dial ----
    /** Songs, albums and playlists pinned to Speed dial on YT Music's Home (at most [SPEED_DIAL_SIZE]). */
    private val _speedDial = MutableStateFlow<List<MediaItemModel>>(emptyList())
    val speedDial: StateFlow<List<MediaItemModel>> = _speedDial.asStateFlow()
    const val SPEED_DIAL_SIZE = 9

    fun isPinned(id: String): Boolean = _speedDial.value.any { it.id == id }

    fun togglePin(item: MediaItemModel) {
        _speedDial.value = if (isPinned(item.id)) _speedDial.value.filter { it.id != item.id }
        else (_speedDial.value + item).takeLast(SPEED_DIAL_SIZE)
        persist("speed_dial", _speedDial.value)
    }

    /** What Speed dial shows: the pins, then the most recent distinct songs played, up to nine. */
    fun speedDialItems(pins: List<MediaItemModel> = _speedDial.value, played: List<MediaItemModel> = _history.value): List<MediaItemModel> {
        val recentSongs = played.filter { it.contentType == MediaContentType.MUSIC_TRACK && pins.none { p -> p.id == it.id } }
            .distinctBy { it.id }
        return (pins + recentSongs).take(SPEED_DIAL_SIZE)
    }

    // ---- liked videos ----
    private val _liked = MutableStateFlow<List<MediaItemModel>>(emptyList())
    val liked: StateFlow<List<MediaItemModel>> = _liked.asStateFlow()

    fun isLiked(id: String): Boolean = _liked.value.any { it.id == id }

    fun toggleLike(item: MediaItemModel) =
        setRating(item, if (isLiked(item.id)) AccountApi.Rating.NONE else AccountApi.Rating.LIKE)

    /** Removes the like and returns what puts it back, in its place in the list. */
    fun removeLike(item: MediaItemModel): () -> Unit {
        val before = _liked.value
        if (!isLiked(item.id)) return {}
        setRating(item, AccountApi.Rating.NONE)
        return undoable {
            val disliked = _disliked.value
            _liked.update { restoreItem(it, before, item.id) }
            persist("liked", _liked.value)
            _disliked.value = disliked - item.id
            persistStrings("disliked", _disliked.value.toList())
            remote("Couldn't like this on your account", key = "rate:${item.id}", undo = {
                _liked.update { list -> list.filter { it.id != item.id } }
                persist("liked", _liked.value)
            }) { AccountApi.rate(item.id, AccountApi.Rating.LIKE) }
        }
    }

    // ---- disliked videos (a personal mark; the count shown comes from a separate service) ----
    private val _disliked = MutableStateFlow<Set<String>>(emptySet())
    val disliked: StateFlow<Set<String>> = _disliked.asStateFlow()

    fun isDisliked(id: String): Boolean = id in _disliked.value

    fun toggleDislike(item: MediaItemModel) =
        setRating(item, if (isDisliked(item.id)) AccountApi.Rating.NONE else AccountApi.Rating.DISLIKE)

    /** Likes, dislikes or clears the rating (like and dislike are exclusive), and mirrors it to the account. */
    fun setRating(item: MediaItemModel, rating: AccountApi.Rating) {
        val wasLiked = _liked.value
        val wasDisliked = _disliked.value
        applyRating(item, rating)
        remote(
            when (rating) {
                AccountApi.Rating.LIKE -> "Couldn't like this on your account"
                AccountApi.Rating.DISLIKE -> "Couldn't dislike this on your account"
                AccountApi.Rating.NONE -> "Couldn't remove the rating on your account"
            },
            key = "rate:${item.id}",
            undo = {
                _liked.update { restoreItem(it, wasLiked, item.id) }
                persist("liked", _liked.value)
                _disliked.update { if (item.id in wasDisliked) it + item.id else it - item.id }
                persistStrings("disliked", _disliked.value.toList())
            }
        ) { AccountApi.rate(item.id, rating) }
    }

    private fun applyRating(item: MediaItemModel, rating: AccountApi.Rating) {
        _liked.value = if (rating == AccountApi.Rating.LIKE) {
            listOf(item) + _liked.value.filter { it.id != item.id }
        } else _liked.value.filter { it.id != item.id }
        _disliked.value = if (rating == AccountApi.Rating.DISLIKE) _disliked.value + item.id else _disliked.value - item.id
        persist("liked", _liked.value)
        persistStrings("disliked", _disliked.value.toList())
    }

    // ---- history management ----
    private val _historyPaused = MutableStateFlow(false)
    val historyPaused: StateFlow<Boolean> = _historyPaused.asStateFlow()

    fun setHistoryPaused(paused: Boolean) {
        _historyPaused.value = paused
        prefs?.edit()?.putBoolean("history_paused", paused)?.apply()
    }

    /**
     * Videos taken out of the watch history here. The account's history still lists them, so without
     * this the next sync would bring them back. Watching one again on this device clears its mark.
     */
    @Volatile private var historyRemoved: Set<String> = emptySet()
    private const val MAX_HISTORY_REMOVED = 5_000

    private fun setHistoryRemoved(ids: Set<String>) {
        historyRemoved = ids.toList().takeLast(MAX_HISTORY_REMOVED).toSet()
        persistStrings("history_removed", historyRemoved.toList())
    }

    /**
     * The history was cleared here and no sync has run since. The account lists more than this phone
     * held, so the next sync marks all of that as removed too.
     */
    @Volatile private var historyCleared = false

    /** Only for a clear while signed in: an account added later keeps its history. */
    internal fun setHistoryCleared(cleared: Boolean) {
        historyCleared = cleared
        prefs?.edit()?.putBoolean("history_cleared", cleared)?.apply()
    }

    /** After a clear: everything the account lists goes, except what was played here since ([playedSince]). */
    internal fun finishClearing(accountHistory: List<MediaItemModel>, playedSince: Set<String>) {
        if (!historyCleared) return
        setHistoryRemoved(historyRemoved + (accountHistory.map { it.id }.toSet() - playedSince))
        setHistoryCleared(false)
    }

    /** The account's history without what was removed here. */
    internal fun withoutRemoved(accountHistory: List<MediaItemModel>): List<MediaItemModel> =
        accountHistory.filter { it.id !in historyRemoved }

    /** Removes the entry and returns what puts it back in its place. */
    fun removeFromHistory(id: String): () -> Unit {
        val before = _history.value
        _history.value = before.filter { it.id != id }
        persist("history", _history.value)
        setHistoryRemoved(historyRemoved + id)
        return undoable {
            setHistoryRemoved(historyRemoved - id)
            // Played again since: it is already back, at the top.
            if (_history.value.none { it.id == id }) {
                _history.value = restoreItem(_history.value, before, id)
                persist("history", _history.value)
            }
        }
    }

    fun clearHistory() {
        setHistoryRemoved(historyRemoved + watchHistory().map { it.id })
        setHistoryCleared(GoogleAccount.isSignedIn())
        _history.value = emptyList()
        persist("history", _history.value)
        WatchPositions.clear()
        WatchedVideos.clear()
    }

    /** YouTube's watch history: everything played except YT Music tracks, which stay in "Listen again". */
    fun watchHistory(all: List<MediaItemModel> = _history.value): List<MediaItemModel> =
        all.filter { it.contentType != MediaContentType.MUSIC_TRACK }

    /** Clears YouTube's watch history and leaves YT Music plays alone. */
    fun clearWatchHistory() {
        val cleared = watchHistory().map { it.id }
        WatchPositions.forgetAll(cleared)
        WatchedVideos.removeAll(cleared)
        setHistoryRemoved(historyRemoved + cleared)
        setHistoryCleared(GoogleAccount.isSignedIn())
        _history.value = _history.value.filter { it.contentType == MediaContentType.MUSIC_TRACK }
        persist("history", _history.value)
    }

    // ---- imports (Google Takeout) ----

    /** Adds channels that are not subscribed yet; returns how many were new. */
    fun importSubscriptions(subs: List<ChannelSub>): Int {
        val existing = _subscriptions.value.map { it.name }.toSet()
        val now = System.currentTimeMillis()
        val fresh = subs.filter { it.name !in existing }.distinctBy { it.name }
            .map { if (it.lastSeenMs == 0L) it.copy(lastSeenMs = now) else it }
        if (fresh.isEmpty()) return 0
        accountEdits.incrementAndGet() // a sync already running must not write over the import
        _subscriptions.value = _subscriptions.value + fresh
        persistSubscriptions()
        return fresh.size
    }

    /** Adds imported watch history behind the existing entries; returns how many of them were kept. */
    fun importHistory(items: List<MediaItemModel>): Int {
        val existing = _history.value.map { it.id }.toSet()
        val fresh = items.filter { it.id !in existing }.distinctBy { it.id }
        if (fresh.isEmpty()) return 0
        accountEdits.incrementAndGet()
        _history.value = (_history.value + fresh).take(MAX_HISTORY)
        persist("history", _history.value)
        val freshIds = fresh.map { it.id }.toSet()
        val added = _history.value.filter { it.id in freshIds }
        keepThroughSync(added)
        return added.size
    }

    /**
     * History brought in from a file is on this phone only, like videos played here: without the mark
     * the next account sync replaced it with the account's list.
     */
    private fun keepThroughSync(items: List<MediaItemModel>) {
        val ids = items.filter { it.contentType != MediaContentType.MUSIC_TRACK }.map { it.id }.toSet()
        if (ids.isEmpty()) return
        playedHere.update { it + ids }
        persistStrings("played_here", playedHere.value.toList())
        if (ids.any { it in historyRemoved }) setHistoryRemoved(historyRemoved - ids)
    }

    /** Resets all in-memory state; used by unit tests (nothing is persisted without [init]). */
    internal fun resetForTest() {
        prefs = null
        blobPrefs = null
        restoredPlaylists = emptySet()
        playedHere.value = emptySet()
        historyRemoved = emptySet()
        historyCleared = false
        _saved.value = emptyList()
        _history.value = emptyList()
        _downloads.value = emptyList()
        _subscriptions.value = emptyList()
        _playlists.value = emptyList()
        _liked.value = emptyList()
        _disliked.value = emptySet()
        _historyPaused.value = false
        _notificationsEnabled.value = true
        _breakMinutes.value = 0
        _bedtimeMinute.value = -1
        _inbox.value = emptyList()
        _inboxSeenAtMs.value = 0L
        _searchHistory.value = emptyList()
        _hidden.value = Hidden()
        _clips.value = emptyList()
        _speedDial.value = emptyList()
    }

    /** Item list <-> JSON, shared with other repositories that persist media items. */
    internal fun encodeItems(items: List<MediaItemModel>): String = JSONArray(items.map(::toJson)).toString()
    internal fun decodeItems(json: String?): List<MediaItemModel> = read(json)

    // ---- backup / restore (local file; there is no cloud sync) ----

    /** Everything worth moving to another device, as JSON (downloads are files and are not included). */
    fun exportBackup(): String = JSONObject()
        .put("app", "NexusStream") // backup format id, kept so older backups still restore
        .put("format", 1)
        .put("saved", JSONArray(encodeItems(_saved.value)))
        .put("liked", JSONArray(encodeItems(_liked.value)))
        .put("history", JSONArray(encodeItems(_history.value)))
        .put("disliked", JSONArray(_disliked.value.toList()))
        .put("playlists", JSONArray(_playlists.value.map { playlist ->
            JSONObject()
                .put("id", playlist.id)
                .put("name", playlist.name)
                .put("remote", playlist.remoteId)
                .put("privacy", playlist.privacy)
                .put("items", JSONArray(encodeItems(playlist.items)))
        }))
        .put("clips", JSONArray(clipsToJson(_clips.value)))
        .put("speedDial", JSONArray(encodeItems(_speedDial.value)))
        .put("subscriptions", subscriptionsToJson(_subscriptions.value))
        .put("searchHistory", JSONArray(_searchHistory.value))
        .put("hiddenVideos", JSONArray(_hidden.value.videoIds.toList()))
        .put("hiddenChannels", JSONArray(_hidden.value.channels.toList()))
        .put("settings", AppSettings.exportJson())
        .toString()

    /**
     * Replaces the library with a backup made by [exportBackup]. Returns false if it is not one, or
     * was made by a newer version. A list the file doesn't have is left as it is, and a damaged
     * entry is skipped without taking its list with it.
     */
    fun importBackup(json: String): Boolean {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return false
        if (root.optString("app") != "NexusStream" || root.optInt("format", 1) > 1) return false

        // A sync already running must not write the old lists back over the restored ones.
        accountEdits.incrementAndGet()
        fun items(key: String): List<MediaItemModel>? = root.optJSONArray(key)?.let { read(it.toString()) }
        fun strings(key: String): List<String>? = root.optJSONArray(key)?.let { readStrings(it.toString()) }

        items("saved")?.let { _saved.value = it; persist("saved", it) }
        items("liked")?.let { _liked.value = it; persist("liked", it) }
        items("history")?.let {
            _history.value = it
            persist("history", it)
            keepThroughSync(it)
        }
        strings("disliked")?.let { _disliked.value = it.toSet(); persistStrings("disliked", it) }
        root.optJSONArray("playlists")?.let {
            _playlists.value = readPlaylists(it.toString())
            persistPlaylists()
            setRestoredPlaylists(_playlists.value.filter { p -> p.remoteId.isNotEmpty() }.map { p -> p.id }.toSet())
        }
        root.optJSONArray("clips")?.let { _clips.value = clipsFromJson(it.toString()); persistClips() }
        items("speedDial")?.let {
            _speedDial.value = it.take(SPEED_DIAL_SIZE)
            persist("speed_dial", _speedDial.value)
        }
        root.optJSONArray("subscriptions")?.let {
            _subscriptions.value = subscriptionsFromJson(it.toString())
            persistSubscriptions()
        }
        strings("searchHistory")?.let { _searchHistory.value = it; persistStrings("search_history", it) }
        _hidden.value = Hidden(
            videoIds = strings("hiddenVideos")?.toSet() ?: _hidden.value.videoIds,
            channels = strings("hiddenChannels")?.toSet() ?: _hidden.value.channels
        )
        persistStrings("hidden_videos", _hidden.value.videoIds.toList())
        persistStrings("hidden_channels", _hidden.value.channels.toList())
        root.optJSONObject("settings")?.let { AppSettings.importJson(it) }
        return true
    }

    /**
     * Account playlists that came from a backup and haven't been compared with the account yet. One
     * that was deleted there since would vanish again at the next sync.
     */
    @Volatile private var restoredPlaylists: Set<String> = emptySet()

    private fun setRestoredPlaylists(ids: Set<String>) {
        restoredPlaylists = ids
        persistStrings("restored_playlists", ids.toList())
    }

    /** Restored playlists the account no longer has become playlists of this device (and are uploaded again). */
    internal fun detachMissing(playlists: List<Playlist>, restored: Set<String>, onAccount: Set<String>): List<Playlist> =
        playlists.map {
            if (it.id !in restored || it.remoteId.isEmpty() || it.remoteId in onAccount) it
            else it.copy(
                // "yt:" ids leave with the account at sign-out; this one is the reader's own again.
                id = if (it.id.startsWith("yt:")) java.util.UUID.randomUUID().toString() else it.id,
                remoteId = "",
                privacy = ""
            )
        }

    // ---- small key/value store for other repositories (e.g. unfinished downloads) ----
    /** Whether saved data can be read yet. Before that, "nothing saved" only means "not known". */
    internal val canRead: Boolean get() = prefs != null

    fun loadBlob(key: String): String? {
        val own = blobPrefs
        // Blobs saved by earlier versions are still in the library's file until written again.
        return if (own != null && own.contains("blob_$key")) own.getString("blob_$key", null)
        else prefs?.getString("blob_$key", null)
    }

    fun saveBlob(key: String, value: String) {
        (blobPrefs ?: prefs)?.edit()?.putString("blob_$key", value)?.apply()
    }

    /** For tests: the two preference files. */
    internal fun useStoresForTest(library: android.content.SharedPreferences, blobs: android.content.SharedPreferences) {
        prefs = library
        blobPrefs = blobs
    }

    @Synchronized // a worker and the activity can start together: the second waits for the loaded lists
    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        blobPrefs = context.applicationContext.getSharedPreferences(BLOB_PREFS, Context.MODE_PRIVATE)
        prefs = p
        _saved.value = read(p.getString("saved", null))
        _history.value = read(p.getString("history", null))
        playedHere.value = readStrings(p.getString("played_here", null)).toSet()
        leftFeedback = readStrings(p.getString("unsent_feedback", null))
        unsentFeedback.value = leftFeedback.toSet()
        _liked.value = read(p.getString("liked", null))
        _disliked.value = readStrings(p.getString("disliked", null)).toSet()
        _playlists.value = readPlaylists(p.getString("playlists", null))
        restoredPlaylists = readStrings(p.getString("restored_playlists", null)).toSet()
        _clips.value = clipsFromJson(p.getString("clips", null))
        _speedDial.value = read(p.getString("speed_dial", null))
        historyCleared = p.getBoolean("history_cleared", false)
        historyRemoved = readStrings(p.getString("history_removed", null)).toSet()
        _historyPaused.value = p.getBoolean("history_paused", false)
        _notificationsEnabled.value = p.getBoolean("notifications_enabled", true)
        _breakMinutes.value = p.getInt("break_minutes", 0)
        _bedtimeMinute.value = p.getInt("bedtime_minute", -1)
        _inbox.value = read(p.getString("inbox", null))
        _inboxSeenAtMs.value = p.getLong("inbox_seen", 0L)
        _subscriptions.value = subscriptionsFromJson(p.getString("subscriptions", null))
        _searchHistory.value = readStrings(p.getString("search_history", null))
        _hidden.value = Hidden(
            videoIds = readStrings(p.getString("hidden_videos", null)).toSet(),
            channels = readStrings(p.getString("hidden_channels", null)).toSet()
        )
        // Drop downloads whose files were deleted.
        _downloads.value = read(p.getString("downloads", null)).filter { item ->
            item.audioUrl.removePrefix("file://").let { path -> java.io.File(path).exists() }
        }
        // Cards drawn before this point had no progress to show.
        WatchedVideos.ensureLoaded()
        WatchPositions.reload()
    }

    fun isSaved(id: String): Boolean = _saved.value.any { it.id == id }

    fun toggleSave(item: MediaItemModel) {
        val before = _saved.value
        val adding = !isSaved(item.id)
        _saved.value = if (!adding) _saved.value.filter { it.id != item.id } else listOf(item) + _saved.value
        persist("saved", _saved.value)
        remote("Couldn't update Watch later on your account", key = "wl:${item.id}", undo = {
            _saved.update { restoreItem(it, before, item.id) }
            persist("saved", _saved.value)
        }) {
            if (adding) AccountApi.addVideo(AccountApi.WATCH_LATER, item.id)
            else AccountApi.removeVideo(AccountApi.WATCH_LATER, item.id)
        }
    }

    /** Takes the item out of Watch later and returns what puts it back in its place. */
    fun removeSaved(item: MediaItemModel): () -> Unit {
        val before = _saved.value
        if (!isSaved(item.id)) return {}
        toggleSave(item)
        return undoable {
            _saved.update { restoreItem(it, before, item.id) }
            persist("saved", _saved.value)
            remote("Couldn't update Watch later on your account", key = "wl:${item.id}", undo = {
                _saved.update { list -> list.filter { it.id != item.id } }
                persist("saved", _saved.value)
            }) { AccountApi.addVideo(AccountApi.WATCH_LATER, item.id) }
        }
    }

    // ---- pulling the account's library ----

    private val _accountSyncing = MutableStateFlow(false)
    val accountSyncing: StateFlow<Boolean> = _accountSyncing.asStateFlow()
    @Volatile private var lastAccountSyncMs = 0L

    /**
     * Replaces Liked videos, Watch later, playlists and subscriptions with the signed-in account's
     * (playlists made on this device before signing in are uploaded). Throttled unless [force].
     */
    fun syncAccount(force: Boolean = false) {
        if (!GoogleAccount.isSignedIn() || _accountSyncing.value) return
        if (!force && System.currentTimeMillis() - lastAccountSyncMs < 5 * 60_000L) return
        _accountSyncing.value = true
        repoScope.launch {
            try {
                sendLeftFeedback()
                // Right after sign-in YouTube can still refuse the brand-new session for a moment:
                // try a few times before saying anything.
                var result = runCatching { pullAccount() }
                for (wait in listOf(3_000L, 8_000L)) {
                    if (result.isSuccess || !GoogleAccount.isSignedIn()) break
                    kotlinx.coroutines.delay(wait)
                    result = runCatching { pullAccount() }
                }
                // Something was changed here meanwhile: that part is fetched on the next sync, soon.
                result.onSuccess { complete -> if (complete) lastAccountSyncMs = System.currentTimeMillis() }.onFailure {
                    android.util.Log.w("AccountSync", "pull failed", it)
                    if (GoogleAccount.isSignedIn()) _syncErrors.tryEmit("Couldn't load your YouTube library: ${it.message}")
                }
            } finally {
                _accountSyncing.value = false
            }
        }
    }

    /**
     * Fetches the account's library. Runs for several seconds, so before each list is replaced it
     * checks that the same account is still signed in (signing out half way used to bring the old
     * account's likes and playlists back) and that nothing was changed here in the meantime (a like
     * made during the sync used to vanish). Returns false when a list was left alone for that reason.
     */
    private fun pullAccount(): Boolean {
        val session = accountSession.get()
        val identity = GoogleAccount.identity.value
        val edits = accountEdits.get()
        fun settled(): Boolean {
            check(accountSession.get() == session && GoogleAccount.identity.value == identity && GoogleAccount.isSignedIn()) {
                "The account changed"
            }
            return accountEditsPending.get() == 0 && accountEdits.get() == edits
        }
        val localById = (_liked.value + _saved.value + _playlists.value.flatMap { it.items }).associateBy { it.id }
        fun keepLocal(items: List<AccountApi.Entry>) = items.map { localById[it.item.id] ?: it.item }

        // YouTube's Liked videos (LL) holds every like; the songs among them are YT Music's
        // Liked music (LM). Tag those as music so each app shows only its own.
        // A list YouTube didn't hand over in full only adds to what is here: replacing with a part
        // of it removed likes and videos from the phone.
        val likedMusic = runCatching { AccountApi.playlistContents(AccountApi.LIKED_MUSIC) }.getOrNull()
        val musicEntries = likedMusic?.entries.orEmpty()
        val musicIds = musicEntries.map { it.item.id }.toSet()
        val likedVideos = AccountApi.playlistContents(AccountApi.LIKED)
        val allLiked = keepLocal(likedVideos.entries) + musicEntries.map { localById[it.item.id] ?: it.item }
        if (settled()) {
            val unread = _liked.value.filter {
                !likedVideos.complete || (likedMusic?.complete != true && it.contentType == MediaContentType.MUSIC_TRACK)
            }
            _liked.value = (allLiked + unread).distinctBy { it.id }.map {
                if (it.id in musicIds) it.copy(contentType = MediaContentType.MUSIC_TRACK) else it
            }
            persist("liked", _liked.value)
            _disliked.value = _disliked.value - _liked.value.map { it.id }.toSet()
        }
        val watchLater = AccountApi.playlistContents(AccountApi.WATCH_LATER)
        if (settled()) {
            _saved.value = keepUnread(keepLocal(watchLater.entries), _saved.value, watchLater.complete)
            persist("saved", _saved.value)
        }

        val remote = AccountApi.playlistsFor("dQw4w9WgXcQ")
            // Watch later is always listed: nothing at all means YouTube didn't answer properly.
            .also { check(it.isNotEmpty()) { "YouTube didn't return the playlists" } }
            .filter { it.id != AccountApi.WATCH_LATER && it.id != AccountApi.LIKED }
        if (restoredPlaylists.isNotEmpty() && settled()) {
            val onAccount = remote.map { it.id }.toSet()
            _playlists.update { detachMissing(it, restoredPlaylists, onAccount) }
            persistPlaylists()
            setRestoredPlaylists(emptySet())
        }
        val byRemote = _playlists.value.filter { it.remoteId.isNotEmpty() }.associateBy { it.remoteId }
        val pulled = remote.map { r ->
            // One playlist that can't be read keeps what is here; it must not stop the whole sync.
            val items = runCatching {
                val contents = AccountApi.playlistContents(r.id)
                keepUnread(keepLocal(contents.entries), byRemote[r.id]?.items.orEmpty(), contents.complete)
            }.getOrElse { byRemote[r.id]?.items ?: emptyList() }
            byRemote[r.id]?.copy(name = r.title, items = items, privacy = r.privacy) ?: Playlist("yt:${r.id}", r.title, items, r.id, r.privacy)
        }
        // Playlists that only live on this device go up to the account.
        // The new id is kept right away, so an interrupted sync never uploads the same one twice.
        val localOnly = if (settled()) _playlists.value.filter { it.remoteId.isEmpty() } else emptyList()
        for (local in localOnly) {
            settled()
            runCatching { AccountApi.createPlaylist(local.name, local.items.map { it.id }) }.getOrNull()?.let { newId ->
                updatePlaylist(local.id) { it.copy(remoteId = newId, privacy = "PRIVATE") }
            }
        }
        if (settled()) {
            val kept = localOnly.map { it.id }.toSet()
            _playlists.update { now -> pulled + now.filter { it.id in kept } }
            persistPlaylists()
        }

        val channels = InnerTube.channels()
        if (channels.isNotEmpty() && settled()) syncGoogleSubscriptions(channels)

        // Watch history: the account's YouTube history is the truth for YouTube; YT Music plays
        // on this device are kept alongside for Listen again.
        if (!_historyPaused.value) {
            val accountHistory = runCatching { InnerTube.fullHistory() }.getOrDefault(emptyList())
            settled()
            if (accountHistory.isNotEmpty()) {
                val music = _history.value.filter { it.contentType == MediaContentType.MUSIC_TRACK }
                val musicIds = music.map { it.id }.toSet()
                val sinceClear = _history.value.map { it.id }.toSet()
                finishClearing(accountHistory, sinceClear)
                val fromAccount = withoutRemoved(accountHistory).filter { it.id !in musicIds }
                // Videos played here may not have reached the account yet, and those watched
                // offline never do: they stay until the account lists them.
                val local = _history.value.filter { it.contentType != MediaContentType.MUSIC_TRACK }
                val onAccount = fromAccount.map { it.id }.toSet()
                playedHere.update { played -> played.filter { id -> id !in onAccount && local.any { it.id == id } }.toSet() }
                _history.value = (mergeHistory(local, fromAccount, playedHere.value) + music)
                    .distinctBy { it.id }.take(MAX_HISTORY)
                persist("history", _history.value)
                persistStrings("played_here", playedHere.value.toList())
            }
        }
        return settled()
    }

    /** [fetched] as it is when the whole list was read; otherwise with what is only here kept behind it. */
    internal fun keepUnread(fetched: List<MediaItemModel>, local: List<MediaItemModel>, complete: Boolean): List<MediaItemModel> {
        if (complete) return fetched
        val ids = fetched.map { it.id }.toSet()
        return fetched + local.filter { it.id !in ids }
    }

    /**
     * Signing out: everything that came from the Google account leaves with it (subscriptions,
     * liked and disliked videos, Watch later, the account's playlists and its notifications).
     * Downloads, watch history and playlists made only on this device stay.
     */
    fun clearAccountData() {
        accountSession.incrementAndGet()
        leftFeedback = emptyList()
        unsentFeedback.value = emptySet()
        persistStrings("unsent_feedback", emptyList())
        setHistoryRemoved(emptySet())
        setHistoryCleared(false)
        _subscriptions.value = emptyList()
        persistSubscriptions()
        _liked.value = emptyList()
        persist("liked", _liked.value)
        _disliked.value = emptySet()
        persistStrings("disliked", emptyList())
        _saved.value = emptyList()
        persist("saved", _saved.value)
        _playlists.value = _playlists.value.filter { it.remoteId.isEmpty() && !it.id.startsWith("yt:") }
        persistPlaylists()
        _inbox.value = emptyList()
        persist("inbox", _inbox.value)
        lastAccountSyncMs = 0L
    }

    /** Videos in the history that were played on this device and that the account doesn't list yet. */
    private val playedHere = MutableStateFlow<Set<String>>(emptySet())

    /**
     * The account's history with the [keep] items of the [local] one in their place: right before
     * the next older video both have.
     */
    internal fun mergeHistory(local: List<MediaItemModel>, account: List<MediaItemModel>, keep: Set<String>): List<MediaItemModel> {
        val out = account.toMutableList()
        val onAccount = account.map { it.id }.toSet()
        var anchor: String? = null
        for (item in local.asReversed()) {
            if (item.id in onAccount) {
                anchor = item.id
            } else if (item.id in keep) {
                val at = anchor?.let { id -> out.indexOfFirst { it.id == id } } ?: out.size
                out.add(at, item)
                anchor = item.id
            }
        }
        return out
    }

    /** YouTube's Liked videos: likes that aren't YT Music songs. */
    fun likedVideos(all: List<MediaItemModel> = _liked.value): List<MediaItemModel> =
        all.filter { it.contentType != MediaContentType.MUSIC_TRACK }

    /** YT Music's Liked music. */
    fun likedSongs(all: List<MediaItemModel> = _liked.value): List<MediaItemModel> =
        all.filter { it.contentType == MediaContentType.MUSIC_TRACK }

    fun recordPlayed(item: MediaItemModel) {
        if (_historyPaused.value || GoogleAccount.incognito.value) return
        if (item.contentType != MediaContentType.MUSIC_TRACK && item.id !in playedHere.value) {
            val known = _history.value.map { it.id }.toSet()
            playedHere.update { played -> played.filter { it in known }.toSet() + item.id }
            persistStrings("played_here", playedHere.value.toList())
        }
        if (item.id in historyRemoved) setHistoryRemoved(historyRemoved - item.id)
        _history.value = (listOf(item) + _history.value.filter { it.id != item.id }).take(MAX_HISTORY)
        persist("history", _history.value)
    }

    fun addDownload(localItem: MediaItemModel) {
        _downloads.update { list -> listOf(localItem) + list.filter { it.id != localItem.id } }
        persist("downloads", _downloads.value)
    }

    fun removeDownload(id: String) {
        _downloads.value.firstOrNull { it.id == id }?.let {
            runCatching { java.io.File(it.audioUrl.removePrefix("file://")).delete() }
        }
        _downloads.update { list -> list.filter { it.id != id } }
        persist("downloads", _downloads.value)
    }

    // ---- serialization ----

    private fun persist(key: String, items: List<MediaItemModel>) {
        saveScope.launch {
            val json = JSONArray(items.map(::toJson)).toString()
            prefs?.edit()?.putString(key, json)?.commit()
        }
    }

    /** Items as JSON text, in the same format as the library (used by [DiskCache] snapshots). */
    internal fun itemsToJson(items: List<MediaItemModel>): String = JSONArray(items.map(::toJson)).toString()

    /** Items back from [itemsToJson]; an empty list for anything unreadable. */
    internal fun itemsFromJson(json: String?): List<MediaItemModel> = read(json)

    private fun toJson(i: MediaItemModel) = JSONObject().apply {
        put("id", i.id); put("title", i.title); put("artist", i.artistOrChannel)
        put("audioUrl", i.audioUrl); put("videoUrl", i.videoUrl)
        put("art", i.artworkUrl); put("avatar", i.channelAvatarUrl)
        put("duration", i.durationMs); put("views", i.viewsOrPlays); put("date", i.publishDate)
        put("source", i.sourceUrl); put("music", i.contentType == MediaContentType.MUSIC_TRACK)
        put("c1", i.dominantColor.toArgb()); put("c2", i.secondaryColor.toArgb())
        put("chUrl", i.channelUrl); put("pub", i.publishedAtMs); put("live", i.isLive)
        if (i.albumId.isNotEmpty()) { put("album", i.albumId); put("albumName", i.albumName) }
        if (i.videoId.isNotEmpty()) put("vid", i.videoId)
    }

    private fun read(json: String?): List<MediaItemModel> {
        if (json.isNullOrEmpty()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { index -> runCatching {
                val o = arr.getJSONObject(index)
                MediaItemModel(
                    id = o.getString("id"),
                    title = o.getString("title"),
                    artistOrChannel = o.optString("artist"),
                    audioUrl = o.optString("audioUrl"),
                    videoUrl = o.optString("videoUrl"),
                    artworkUrl = o.optString("art"),
                    channelAvatarUrl = o.optString("avatar"),
                    durationMs = o.optLong("duration"),
                    viewsOrPlays = o.optString("views"),
                    publishDate = o.optString("date"),
                    sourceUrl = o.optString("source"),
                    contentType = if (o.optBoolean("music")) MediaContentType.MUSIC_TRACK else MediaContentType.YOUTUBE_VIDEO,
                    dominantColor = Color(o.optInt("c1")),
                    secondaryColor = Color(o.optInt("c2")),
                    channelUrl = o.optString("chUrl"),
                    publishedAtMs = o.optLong("pub"),
                    isLive = o.optBoolean("live"),
                    albumId = o.optString("album"),
                    albumName = o.optString("albumName"),
                    videoId = o.optString("vid")
                )
            }.getOrNull() }
        }.getOrDefault(emptyList())
    }
}
