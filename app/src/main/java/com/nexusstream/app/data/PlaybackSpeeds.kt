package com.nexusstream.app.data

import org.json.JSONObject

/**
 * The playback speed chosen for each video, so a lecture you watch at 1.5x opens at 1.5x next time
 * and everything else stays at normal speed. Kept on this device; 1x is never stored.
 */
object PlaybackSpeeds {
    private const val KEY = "playback_speeds"
    private const val MAX_ENTRIES = 300

    private var cache: JSONObject? = null

    @Synchronized
    private fun all(): JSONObject =
        cache ?: runCatching { JSONObject(LibraryRepository.loadBlob(KEY) ?: "{}") }.getOrDefault(JSONObject()).also { cache = it }

    /** The speed saved for [videoId], or 1 when there is none. */
    @Synchronized
    fun speedFor(videoId: String): Float =
        all().optJSONObject(videoId)?.optDouble("s", 1.0)?.toFloat()?.takeIf { it > 0f } ?: 1f

    @Synchronized
    fun save(videoId: String, speed: Float) {
        if (videoId.isBlank() || GoogleAccount.incognito.value) return
        val updated = put(all(), videoId, speed, System.currentTimeMillis())
        cache = updated
        LibraryRepository.saveBlob(KEY, updated.toString())
    }

    internal fun put(all: JSONObject, videoId: String, speed: Float, now: Long): JSONObject {
        if (Math.abs(speed - 1f) < 0.001f) {
            all.remove(videoId)
            return all
        }
        all.put(videoId, JSONObject().put("s", speed.toDouble()).put("t", now))
        if (all.length() > MAX_ENTRIES) {
            all.keys().asSequence().toList()
                .sortedBy { all.optJSONObject(it)?.optLong("t", 0L) ?: 0L }
                .take(all.length() - MAX_ENTRIES)
                .forEach { all.remove(it) }
        }
        return all
    }
}
