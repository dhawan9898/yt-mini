package com.nexusstream.app.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Channel pictures by channel, shared by every screen. Some feeds (the official chart, related
 * videos, links opened from outside) list a video without its channel's picture; the first card
 * or watch page that needs it asks once, and every other card of that channel gets it too.
 */
object ChannelAvatars {
    private val _known = MutableStateFlow<Map<String, String>>(emptyMap())
    val known: StateFlow<Map<String, String>> = _known.asStateFlow()

    /** When each channel was last asked for. One still unknown a while later (offline then?) is asked again. */
    private val asked = ConcurrentHashMap<String, Long>()
    private const val ASK_AGAIN_MS = 5 * 60_000L

    internal fun shouldAsk(key: String, now: Long): Boolean {
        var due = false
        asked.compute(key) { _, at ->
            if (at == null || now - at >= ASK_AGAIN_MS) {
                due = true
                now
            } else at
        }
        return due
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(3) + SafeCoroutines.handler("ChannelAvatars"))

    private val CHANNEL_ID = Regex("""channel/(UC[\w-]{22})""")

    /** The same channel written as /channel/UC..., with or without "www." or "m.", gives one key. */
    internal fun key(channelUrl: String): String? {
        if (channelUrl.isBlank()) return null
        CHANNEL_ID.find(channelUrl)?.let { return it.groupValues[1] }
        return channelUrl.substringAfter("youtube.com/", channelUrl).trimEnd('/').lowercase().ifEmpty { null }
    }

    fun get(channelUrl: String): String? = key(channelUrl)?.let { _known.value[it] }

    /** Remembers a picture a feed already gave for [channelUrl]. */
    fun record(channelUrl: String, avatarUrl: String) {
        val k = key(channelUrl) ?: return
        if (avatarUrl.isEmpty() || _known.value[k] == avatarUrl) return
        _known.update { it + (k to avatarUrl) }
        scheduleSave()
    }

    // ---- kept on disk, so pictures found once are not looked up again after a restart ----

    private const val DISK_KEY = "channel_avatars"
    private const val MAX_SAVED = 800
    private val saveScheduled = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Loads the saved pictures in the background (call once at start; entries found since win). */
    fun restore() {
        scope.launch {
            val text = DiskCache.read(DISK_KEY, 14L * 24 * 60 * 60_000L) ?: return@launch
            val saved = runCatching {
                val o = org.json.JSONObject(text)
                o.keys().asSequence().associateWith { o.optString(it) }.filterValues { it.isNotEmpty() }
            }.getOrNull() ?: return@launch
            _known.update { current -> saved + current }
        }
    }

    private fun scheduleSave() {
        if (!saveScheduled.compareAndSet(false, true)) return
        scope.launch {
            kotlinx.coroutines.delay(3_000)
            saveScheduled.set(false)
            val all = _known.value
            val kept = if (all.size > MAX_SAVED) all.entries.toList().takeLast(MAX_SAVED).associate { it.key to it.value } else all
            DiskCache.write(DISK_KEY, org.json.JSONObject(kept as Map<*, *>).toString())
        }
    }

    /** Channels asked for in the last moment, looked up together (one API unit per 50 channels). */
    private val pending: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val flushScheduled = java.util.concurrent.atomic.AtomicBoolean(false)

    /** How long requests are gathered before one batched lookup: a screen of cards asks within it. */
    private const val BATCH_WINDOW_MS = 250L

    /**
     * Looks the picture up in the background unless it is known or was already asked for. Requests
     * made while a screen of cards appears are gathered into one batched lookup instead of one
     * request (and one API unit) per card.
     */
    fun request(channelUrl: String) {
        val k = key(channelUrl) ?: return
        if (_known.value.containsKey(k) || !shouldAsk(k, System.currentTimeMillis())) return
        pending += channelUrl
        if (flushScheduled.compareAndSet(false, true)) {
            scope.launch {
                kotlinx.coroutines.delay(BATCH_WINDOW_MS)
                flushScheduled.set(false)
                val batch = pending.toList()
                pending.removeAll(batch.toSet())
                if (batch.isEmpty()) return@launch
                YouTubeRepository.channelAvatars(batch).getOrNull()?.forEach { (url, avatar) -> record(url, avatar) }
            }
        }
    }
}
