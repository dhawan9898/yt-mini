package com.nexusstream.app.data

import org.json.JSONObject

/**
 * Where each video was left off, so it resumes there the way YouTube does (and shows the red
 * progress bar). Kept on this device; music and Shorts always start from the beginning.
 */
object WatchPositions {
    private const val KEY = "watch_positions"
    private const val MAX_ENTRIES = 500
    /** Too early to count as started, or close enough to the end to count as finished. */
    private const val MIN_MS = 5_000L
    private const val END_MARGIN_MS = 15_000L

    private var cache: JSONObject? = null

    @Synchronized
    private fun all(): JSONObject =
        cache ?: runCatching { JSONObject(LibraryRepository.loadBlob(KEY) ?: "{}") }.getOrDefault(JSONObject()).also { cache = it }

    /** Saves [positionMs] of [durationMs] for [videoId]; a finished or barely started video is forgotten. */
    @Synchronized
    fun save(videoId: String, positionMs: Long, durationMs: Long) {
        if (videoId.isBlank() || GoogleAccount.incognito.value) return
        if (durationMs > 0 && positionMs >= durationMs - END_MARGIN_MS) WatchedVideos.markFinished(videoId)
        val updated = put(all(), videoId, positionMs, durationMs, System.currentTimeMillis())
        cache = updated
        LibraryRepository.saveBlob(KEY, updated.toString())
    }

    /**
     * Where to start [videoId], or 0 when it wasn't left part way. A place synced from the account
     * as a share of the video (its length was unknown then) is turned into a time with [durationMs].
     */
    @Synchronized
    fun resumeAt(videoId: String, durationMs: Long = 0L): Long = resumeAt(all(), videoId, durationMs)

    internal fun resumeAt(all: JSONObject, videoId: String, durationMs: Long): Long {
        val entry = all.optJSONObject(videoId) ?: return 0L
        val position = entry.optLong("p", 0L)
        if (position > 0L) return position
        val share = entry.optDouble("f", 0.0)
        if (share <= 0.0 || durationMs <= 0L) return 0L
        val at = (share * durationMs).toLong()
        return if (at < MIN_MS || at >= durationMs - END_MARGIN_MS) 0L else at
    }

    /** Fraction watched (0..1) for thumbnails' progress bars, or 0 when unknown. */
    @Synchronized
    fun fraction(videoId: String): Float {
        // A finished video shows a full bar, like YouTube.
        val entry = all().optJSONObject(videoId) ?: return if (WatchedVideos.isWatched(videoId)) 1f else 0f
        val duration = entry.optLong("d", 0L)
        if (duration <= 0) return entry.optDouble("f", 0.0).toFloat().coerceIn(0f, 1f)
        return (entry.optLong("p", 0L).toFloat() / duration).coerceIn(0f, 1f)
    }

    /**
     * Resume sync: where the signed-in account says [videoId] was left ([percent] watched, from
     * YouTube's red progress bar on any device). It replaces this device's place unless that was
     * saved in the last [RECENT_LOCAL_MS] (it is newer than what the account has seen).
     */
    @Synchronized
    fun mergeRemote(videoId: String, percent: Int, durationMs: Long) {
        if (videoId.isBlank() || GoogleAccount.incognito.value) return
        if (percent >= FINISHED_PERCENT) WatchedVideos.markFinished(videoId)
        val updated = mergeRemote(all(), videoId, percent, durationMs, System.currentTimeMillis()) ?: return
        cache = updated
        LibraryRepository.saveBlob(KEY, updated.toString())
    }

    /** The positions after merging the account's [percent] for [videoId]; null when nothing changes. */
    internal fun mergeRemote(all: JSONObject, videoId: String, percent: Int, durationMs: Long, now: Long): JSONObject? {
        val local = all.optJSONObject(videoId)
        if (local != null && now - local.optLong("t", 0L) < RECENT_LOCAL_MS) return null
        val pct = percent.coerceIn(0, 100)
        if (pct >= FINISHED_PERCENT) {
            if (local == null) return null
            all.remove(videoId)
            return all
        }
        if (pct <= 0) return null
        if (durationMs > 0) {
            val position = durationMs * pct / 100
            // Already about there (progress bars are whole percents): nothing to write.
            if (local != null && kotlin.math.abs(local.optLong("p", 0L) - position) < SAME_PLACE_MS) return null
            return put(all, videoId, position, durationMs, now)
        }
        val share = pct / 100.0
        if (local != null && kotlin.math.abs(local.optDouble("f", -1.0) - share) < 0.005) return null
        all.put(videoId, JSONObject().put("p", 0L).put("d", 0L).put("f", share).put("t", now))
        return all
    }

    /** A place saved here this recently beats the account's (it hasn't reached YouTube yet). */
    internal const val RECENT_LOCAL_MS = 10 * 60_000L
    private const val FINISHED_PERCENT = 97
    private const val SAME_PLACE_MS = 10_000L

    @Synchronized
    fun clear() {
        cache = JSONObject()
        LibraryRepository.saveBlob(KEY, "{}")
    }

    internal fun put(all: JSONObject, videoId: String, positionMs: Long, durationMs: Long, now: Long): JSONObject {
        val finished = durationMs > 0 && positionMs >= durationMs - END_MARGIN_MS
        if (positionMs < MIN_MS || finished) {
            all.remove(videoId)
            return all
        }
        all.put(videoId, JSONObject().put("p", positionMs).put("d", durationMs).put("t", now))
        if (all.length() > MAX_ENTRIES) {
            val oldest = all.keys().asSequence().toList()
                .sortedBy { all.optJSONObject(it)?.optLong("t", 0L) ?: 0L }
                .take(all.length() - MAX_ENTRIES)
            oldest.forEach { all.remove(it) }
        }
        return all
    }
}
