package com.nexusstream.app.media

import com.nexusstream.app.data.SponsorBlockApi
import com.nexusstream.app.data.SponsorSegment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * SponsorBlock for the playback service: loads the segments of the current video and says which
 * one, if any, to skip at a playback position. Each segment is skipped once, so seeking back into
 * it plays it.
 */
internal class SponsorSkipper(private val scope: CoroutineScope) {
    private var segments: List<SponsorSegment> = emptyList()
    private var job: Job? = null
    private var lastSkippedUuid: String? = null

    /** Forgets the previous video's segments. */
    fun clear() {
        job?.cancel()
        job = null
        segments = emptyList()
        lastSkippedUuid = null
    }

    /**
     * Loads [videoId]'s segments. On songs ([song]), intro/outro/self-promo skips would cut real
     * music, so only the non-music parts are skipped.
     */
    fun load(videoId: String, song: Boolean) {
        clear()
        job = scope.launch {
            val categories = if (song) SponsorBlockApi.MUSIC_CATEGORIES else null
            val result = if (categories != null) SponsorBlockApi.fetch(videoId, categories) else SponsorBlockApi.fetch(videoId)
            segments = result.getOrDefault(emptyList())
        }
    }

    /** The segment to skip at [positionMs] now (marked as skipped), or null. */
    fun segmentToSkip(positionMs: Long): SponsorSegment? {
        val seg = segmentAt(segments, positionMs) ?: return null
        if (seg.uuid == lastSkippedUuid) return null
        lastSkippedUuid = seg.uuid
        return seg
    }

    companion object {
        /** The segment [positionMs] is in, leaving the last 350 ms alone (no seek for nothing). Pure, for tests. */
        internal fun segmentAt(segments: List<SponsorSegment>, positionMs: Long): SponsorSegment? =
            segments.firstOrNull { positionMs >= it.startMs && positionMs < it.endMs - 350 }
    }
}
