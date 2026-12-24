package com.nexusstream.app.media

import com.nexusstream.app.data.watchUrl
import com.nexusstream.app.model.MediaItemModel
import com.nexusstream.app.model.PlaybackMode
import com.nexusstream.app.model.StreamRepeatMode

/**
 * Notices a stream that has silently stopped arriving: the player is waiting for data and nothing
 * new has been buffered for [limitMs]. Such a connection never reports an error by itself, so the
 * spinner used to stay until the user pressed something. A slow connection that still delivers
 * is not a stall.
 */
class StallWatch(private val limitMs: Long = 20_000L) {
    private var sinceMs = -1L
    private var positionMs = 0L
    private var bufferedMs = 0L

    /** Call regularly. True once each time the wait has lasted [limitMs] without any progress. */
    fun stalled(waiting: Boolean, positionMs: Long, bufferedMs: Long, nowMs: Long): Boolean {
        if (!waiting) {
            sinceMs = -1L
            return false
        }
        if (sinceMs < 0 || positionMs != this.positionMs || bufferedMs != this.bufferedMs) {
            sinceMs = nowMs
            this.positionMs = positionMs
            this.bufferedMs = bufferedMs
            return false
        }
        if (nowMs - sinceMs < limitMs) return false
        sinceMs = -1L
        return true
    }
}

/** What plays when the current item ends, or null when nothing does (or it repeats). */
internal fun upcomingItem(
    state: PlaybackState,
    related: List<MediaItemModel>,
    music: Boolean,
    played: Set<String> = emptySet()
): MediaItemModel? = when {
    state.sleepAfterTrack || state.repeatMode == StreamRepeatMode.ONE -> null
    state.queueIndex + 1 < state.queue.size -> state.queue[state.queueIndex + 1]
    state.repeatMode == StreamRepeatMode.ALL -> state.queue.firstOrNull()?.takeIf { state.queue.size > 1 }
    // The music queue grows by itself well before its end.
    music || !state.autoplayNext -> null
    else -> nextAutoplay(related, state.queue, played)
}

/** The related video autoplay goes to: never one in the queue or watched lately (A, B, C, B, C...). */
internal fun nextAutoplay(related: List<MediaItemModel>, queue: List<MediaItemModel>, played: Set<String>): MediaItemModel? =
    related.firstOrNull { rel -> rel.id !in played && queue.none { it.id == rel.id } }

/** Whether the song ending now fades out into another one. */
internal fun fadesIntoNext(state: PlaybackState): Boolean =
    state.repeatMode != StreamRepeatMode.ONE && !state.sleepAfterTrack &&
        (state.queueIndex < state.queue.lastIndex || state.autoplayNext)

/** Whether playback goes on after the app is swiped away from recents. */
internal fun keepsPlayingWithoutTask(playWhenReady: Boolean, ended: Boolean, hasMedia: Boolean, loading: Boolean): Boolean =
    playWhenReady && (loading || (hasMedia && !ended))

/**
 * History, playlists and likes can hold the downloaded copy of a video. Once that file is deleted
 * ([exists] says no) it is streamed like any other.
 */
internal fun streamedIfFileIsGone(item: MediaItemModel, exists: (String) -> Boolean): MediaItemModel {
    if (item.sourceUrl.isNotEmpty() || item.id.length != 11 || !item.audioUrl.startsWith("file:")) return item
    val path = runCatching { java.net.URI(item.audioUrl).path }.getOrNull() ?: return item
    if (exists(path)) return item
    return item.copy(audioUrl = "", videoUrl = "", sourceUrl = item.watchUrl)
}

/** The page whose streams are played: in Video mode a song plays its paired music video. */
internal fun streamSourceOf(item: MediaItemModel, mode: PlaybackMode): String =
    if (mode == PlaybackMode.VIDEO && item.videoId.isNotBlank() && item.sourceUrl.isNotEmpty()) "https://www.youtube.com/watch?v=${item.videoId}"
    else item.sourceUrl
