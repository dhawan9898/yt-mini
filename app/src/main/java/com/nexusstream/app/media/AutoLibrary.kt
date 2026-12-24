package com.nexusstream.app.media

import android.net.Uri
import android.os.Looper
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.nexusstream.app.data.LibraryRepository
import com.nexusstream.app.data.YouTubeRepository
import com.nexusstream.app.model.MediaItemModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * What Android Auto (and other media browsers) see: Liked, Downloads, History and playlists to
 * browse, plus voice / text search. Items carry only an id; playing one hands the list it came
 * from to the service's own queue, which resolves the streams.
 */
@UnstableApi
internal class AutoLibrary(
    private val service: MediaPlaybackService,
    private val scope: CoroutineScope
) : MediaLibrarySession.Callback {
    /** Every item served to a browser, by media id, and the list each one came from. */
    private val known = ConcurrentHashMap<String, MediaItemModel>()
    private val parentOf = ConcurrentHashMap<String, List<MediaItemModel>>()
    private val searchResults = ConcurrentHashMap<String, List<MediaItemModel>>()

    /** History, likes and playlists are only listed for the system, the car, the watch and this app. */
    private fun refused(browser: MediaSession.ControllerInfo): Boolean =
        !mayBrowse(browser.packageName, browser.isTrusted, service.packageName)

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: MediaLibraryService.LibraryParams?
    ): ListenableFuture<LibraryResult<MediaItem>> {
        if (refused(browser)) return Futures.immediateFuture(LibraryResult.ofError(androidx.media3.session.SessionError.ERROR_PERMISSION_DENIED))
        // Android's media controls ask for the "recent" root to offer resuming after a restart.
        if (params?.isRecent == true) {
            LibraryRepository.init(service)
            if (resumeSnapshot() == null) {
                return Futures.immediateFuture(LibraryResult.ofError(androidx.media3.session.SessionError.ERROR_NOT_SUPPORTED))
            }
            return Futures.immediateFuture(LibraryResult.ofItem(folder(RECENT, "Recent"), params))
        }
        return Futures.immediateFuture(LibraryResult.ofItem(folder(ROOT, "yt-mini"), params))
    }

    /** The queue the service last played (kept across the process being killed), if any. */
    private fun resumeSnapshot(): com.nexusstream.app.data.ModeMemory.Snapshot? =
        runCatching { com.nexusstream.app.data.ModeMemory.load(com.nexusstream.app.data.ModeMemory.RESUME) }.getOrNull()
            ?.takeIf { it.item != null }

    /** Set when a resumption was offered: playing its track restores the queue, position and mode. */
    @Volatile private var pendingResume: com.nexusstream.app.data.ModeMemory.Snapshot? = null

    private fun offerResume(snapshot: com.nexusstream.app.data.ModeMemory.Snapshot) {
        snapshot.queue.forEach { known[it.id] = it }
        snapshot.item?.let { parentOf[it.id] = snapshot.queue }
        pendingResume = snapshot
    }

    /**
     * A headset / Bluetooth play button or Android's media controls after the app was killed:
     * hand back the last queue, which [play] gives to the service's own queue.
     */
    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        LibraryRepository.init(service)
        val snapshot = resumeSnapshot()
            ?: return Futures.immediateFailedFuture(UnsupportedOperationException("Nothing to resume"))
        offerResume(snapshot)
        return Futures.immediateFuture(
            MediaSession.MediaItemsWithStartPosition(serve(snapshot.queue), snapshot.index, snapshot.positionMs)
        )
    }

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String
    ): ListenableFuture<LibraryResult<MediaItem>> {
        if (refused(browser)) return Futures.immediateFuture(LibraryResult.ofError(androidx.media3.session.SessionError.ERROR_PERMISSION_DENIED))
        val item = known[mediaId]?.let(::playable) ?: folders().firstOrNull { it.mediaId == mediaId }
        return Futures.immediateFuture(item?.let { LibraryResult.ofItem(it, null) } ?: LibraryResult.ofError(androidx.media3.session.SessionError.ERROR_BAD_VALUE))
    }

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        if (refused(browser)) return Futures.immediateFuture(LibraryResult.ofError(androidx.media3.session.SessionError.ERROR_PERMISSION_DENIED))
        LibraryRepository.init(service)
        val children: List<MediaItem> = when {
            parentId == ROOT -> folders()
            parentId == RECENT -> resumeSnapshot()?.let { snapshot ->
                offerResume(snapshot)
                serve(listOfNotNull(snapshot.item))
            } ?: emptyList()
            parentId == PLAYLISTS -> LibraryRepository.playlists.value.map { folder("$PLAYLIST_PREFIX${it.id}", it.name) }
            else -> serve(itemsFor(parentId))
        }
        return Futures.immediateFuture(LibraryResult.ofItemList(pageOf(children, page, pageSize), params))
    }

    override fun onSearch(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: MediaLibraryService.LibraryParams?
    ): ListenableFuture<LibraryResult<Void>> {
        if (refused(browser)) return Futures.immediateFuture(LibraryResult.ofError(androidx.media3.session.SessionError.ERROR_PERMISSION_DENIED))
        scope.launch {
            val results = YouTubeRepository.searchSongs(query).getOrDefault(emptyList())
            searchResults[query] = results
            session.notifySearchResultChanged(browser, query, results.size, params)
        }
        return Futures.immediateFuture(LibraryResult.ofVoid())
    }

    override fun onGetSearchResult(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        if (refused(browser)) return Futures.immediateFuture(LibraryResult.ofError(androidx.media3.session.SessionError.ERROR_PERMISSION_DENIED))
        val all = serve(searchResults[query].orEmpty())
        return Futures.immediateFuture(LibraryResult.ofItemList(pageOf(all, page, pageSize), params))
    }

    /**
     * Voice requests ("play X on yt-mini") arrive as items with only a search query: they become
     * the first search hits. Browsed items pass through; the session then sets them on the
     * wrapped player, which hands them to [play].
     */
    override fun onAddMediaItems(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>
    ): ListenableFuture<MutableList<MediaItem>> {
        val query = mediaItems.firstOrNull()?.requestMetadata?.searchQuery
        if (query == null || mediaItems.first().mediaId.isNotEmpty()) return Futures.immediateFuture(mediaItems)
        val future = SettableFuture.create<MutableList<MediaItem>>()
        scope.launch {
            // The future must always complete: a car head unit waits on it, and a future that never
            // completes leaves its voice search hanging.
            try {
                val results = YouTubeRepository.searchSongs(query).getOrDefault(emptyList()).take(25)
                future.set(serve(results).toMutableList())
            } catch (e: kotlinx.coroutines.CancellationException) {
                future.cancel(false)
                throw e
            } catch (e: Exception) {
                future.set(mutableListOf())
            }
        }
        return future
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else android.os.Handler(Looper.getMainLooper()).post(block)
    }

    /**
     * The item behind a media id. A car or watch can hold ids from before the app was last closed,
     * when [known] is empty again: those are found in the library and the last queue.
     */
    private fun lookup(id: String): MediaItemModel? {
        known[id]?.let { return it }
        val lists = listOf(
            LibraryRepository.downloads.value, LibraryRepository.liked.value, LibraryRepository.history.value,
            LibraryRepository.saved.value, resumeSnapshot()?.queue.orEmpty()
        ) + LibraryRepository.playlists.value.map { it.items }
        val list = lists.firstOrNull { l -> l.any { it.id == id } } ?: return null
        parentOf[id] = list
        return list.first { it.id == id }.also { known[id] = it }
    }

    /** One page of [all], whatever page and size the other app asks for. */
    private fun <T> pageOf(all: List<T>, page: Int, pageSize: Int): List<T> = pageRange(all.size, page, pageSize).let { all.subList(it.first, it.second) }

    /** Plays [ids] with the service's queue: the whole list the first one was browsed from. */
    fun play(ids: List<String>, startIndex: Int): Boolean {
        if (ids.isEmpty()) return true
        val models = ids.mapNotNull(::lookup)
        if (models.isEmpty()) return false
        val first = models[startIndex.coerceIn(0, models.size - 1)]
        val resume = pendingResume?.takeIf { it.item?.id == first.id }
        pendingResume = null
        if (resume != null) {
            android.os.Handler(Looper.getMainLooper()).post {
                service.playQueue(resume.queue, resume.index, startInVideoMode = resume.video, resumeAtMs = resume.positionMs)
            }
            return true
        }
        val list = if (models.size == 1) parentOf[first.id] ?: models else models
        val start = list.indexOfFirst { it.id == first.id }.coerceAtLeast(0)
        android.os.Handler(Looper.getMainLooper()).post { service.playQueue(list, start) }
        return true
    }

    /**
     * The session's player: controller commands that set items we served go to [play].
     *
     * The real player only ever holds the current video (the queue and autoplay live in the
     * service), so on its own it reports no "next": Android 13+ builds the media notification's
     * buttons from these commands, which left only previous and play/pause. Next and previous
     * are always offered here and go to the service's queue. (Listeners are deliberately not
     * wrapped: re-wrapping them stalled playback.)
     */
    fun wrap(player: Player): Player = object : ForwardingPlayer(player) {
        private val queueCommands = intArrayOf(
            Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
        )

        private fun withQueue(commands: Player.Commands): Player.Commands =
            commands.buildUpon().addAll(*queueCommands).build()

        override fun getAvailableCommands(): Player.Commands = withQueue(super.getAvailableCommands())
        override fun isCommandAvailable(command: Int): Boolean = command in queueCommands || super.isCommandAvailable(command)
        override fun hasNextMediaItem(): Boolean = true
        override fun hasPreviousMediaItem(): Boolean = true

        override fun seekToNext() = onMain {  service.skipToNext() }
        override fun seekToNextMediaItem() = onMain {  service.skipToNext() }
        override fun seekToPrevious() = onMain {  service.skipToPrevious() }
        override fun seekToPreviousMediaItem() = onMain {  service.skipToPrevious() }


        /**
         * Items from a controller carry an id and no address, so ExoPlayer itself can't play them:
         * handing it an unknown one crashed the app. Those are ignored.
         */
        private fun playOrIgnore(ids: List<String>, startIndex: Int = 0) {
            if (!play(ids, startIndex)) android.util.Log.w("AutoLibrary", "Ignored unknown media ids from a controller")
        }

        override fun setMediaItems(mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long) {
            playOrIgnore(mediaItems.map { it.mediaId }, startIndex)
        }

        override fun setMediaItems(mediaItems: MutableList<MediaItem>, resetPosition: Boolean) {
            playOrIgnore(mediaItems.map { it.mediaId })
        }

        override fun setMediaItem(mediaItem: MediaItem) {
            playOrIgnore(listOf(mediaItem.mediaId))
        }

        override fun setMediaItem(mediaItem: MediaItem, startPositionMs: Long) {
            playOrIgnore(listOf(mediaItem.mediaId))
        }

        override fun addMediaItems(mediaItems: MutableList<MediaItem>) {
            playOrIgnore(mediaItems.map { it.mediaId })
        }

        // Lyrics on the lock screen: while a synced line is being sung it takes the artist line of
        // the metadata the session shows (notification, lock screen, Auto, Wear).
        private val listeners = java.util.concurrent.CopyOnWriteArraySet<Player.Listener>()

        init {
            service.lyricsListener = {
                val metadata = mediaMetadata
                val events = Player.Events(
                    androidx.media3.common.FlagSet.Builder().add(Player.EVENT_MEDIA_METADATA_CHANGED).build()
                )
                listeners.forEach { listener ->
                    listener.onMediaMetadataChanged(metadata)
                    listener.onEvents(this, events)
                }
            }
        }

        override fun addListener(listener: Player.Listener) {
            listeners.add(listener)
            super.addListener(listener)
        }

        override fun removeListener(listener: Player.Listener) {
            listeners.remove(listener)
            super.removeListener(listener)
        }

        override fun getMediaMetadata(): MediaMetadata {
            val base = super.getMediaMetadata()
            val line = service.lyricLine ?: return base
            return base.buildUpon().setArtist(line).setSubtitle(line).build()
        }
    }

    private fun itemsFor(parentId: String): List<MediaItemModel> = when {
        parentId == LIKED -> LibraryRepository.liked.value
        parentId == DOWNLOADS -> LibraryRepository.downloads.value
        parentId == HISTORY -> LibraryRepository.history.value.take(100)
        parentId == SAVED -> LibraryRepository.saved.value
        parentId.startsWith(PLAYLIST_PREFIX) -> LibraryRepository.playlists.value
            .firstOrNull { it.id == parentId.removePrefix(PLAYLIST_PREFIX) }?.items.orEmpty()
        else -> emptyList()
    }

    private fun serve(list: List<MediaItemModel>): List<MediaItem> = list.map { model ->
        known[model.id] = model
        parentOf[model.id] = list
        playable(model)
    }

    private fun folders(): List<MediaItem> = listOf(
        folder(LIKED, "Liked"),
        folder(DOWNLOADS, "Downloads"),
        folder(HISTORY, "History"),
        folder(SAVED, "Watch later"),
        folder(PLAYLISTS, "Playlists")
    )

    private fun folder(id: String, title: String): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .build()
        )
        .build()

    private fun playable(model: MediaItemModel): MediaItem = MediaItem.Builder()
        .setMediaId(model.id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(model.title)
                .setArtist(model.artistOrChannel)
                .setArtworkUri(model.artworkUrl.takeIf { it.isNotBlank() }?.let(Uri::parse))
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .build()
        )
        .build()

    companion object {
        /**
         * The system's media controls, Android Auto and Automotive, Assistant and Wear. Android
         * already vouches for most of them (trusted); the names cover phones where it doesn't.
         */
        private val BROWSERS = setOf(
            "android",
            "com.android.systemui",
            "com.android.bluetooth",
            "com.google.android.projection.gearhead",
            "com.android.car.media",
            "com.android.car.carlauncher",
            "com.google.android.carassistant",
            "com.google.android.googlequicksearchbox",
            "com.google.android.apps.googleassistant",
            "com.google.android.wearable.app",
            "com.google.android.wearable.app.cn"
        )

        /** Whether an app may list the library: any installed app can connect to the service. */
        internal fun mayBrowse(packageName: String, trusted: Boolean, ownPackage: String): Boolean =
            trusted || packageName == ownPackage || packageName in BROWSERS

        /** Start and end of a page in a list of [size]; Long math, as other apps may ask for huge pages. */
        internal fun pageRange(size: Int, page: Int, pageSize: Int): Pair<Int, Int> {
            val from = (page.coerceAtLeast(0).toLong() * pageSize.coerceAtLeast(0)).coerceAtMost(size.toLong())
            val to = (from + pageSize.coerceAtLeast(0)).coerceAtMost(size.toLong())
            return from.toInt() to to.toInt()
        }

        const val ROOT = "root"
        const val RECENT = "recent"
        const val LIKED = "liked"
        const val DOWNLOADS = "downloads"
        const val HISTORY = "history"
        const val SAVED = "saved"
        const val PLAYLISTS = "playlists"
        const val PLAYLIST_PREFIX = "pl:"
        /** Media3's error code for an unknown media id. */
        private const val ERROR_BAD_VALUE = -3
    }
}
