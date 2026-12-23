package com.nexusstream.app.data

import com.nexusstream.app.model.MediaItemModel
import org.json.JSONArray
import org.json.JSONObject

/**
 * What each of the two apps (YouTube, YT Music) was playing when you left it: the queue, the track
 * in it, how far into it, and whether it was shown as video. Switching apps closes the player of
 * the one you leave; switching back opens its last track again, paused where you stopped. It is
 * also kept on the device, so it survives the app being closed.
 */
object ModeMemory {
    const val YOUTUBE = "youtube"
    const val MUSIC = "music"
    /**
     * Kept by the playback service itself (whichever app it was playing for), so a headset button,
     * Android's media controls or the car can pick up the queue after the app was killed.
     */
    const val RESUME = "resume"
    private const val MAX_QUEUE = 60
    private const val BEFORE_CURRENT = 10

    class Snapshot(val queue: List<MediaItemModel>, val index: Int, val positionMs: Long, val video: Boolean) {
        val item: MediaItemModel? get() = queue.getOrNull(index)
    }

    private val memory = HashMap<String, Snapshot>()

    /** Trims a long queue to a window around the current track. */
    internal fun snapshotOf(queue: List<MediaItemModel>, index: Int, positionMs: Long, video: Boolean): Snapshot? {
        if (queue.isEmpty() || index !in queue.indices) return null
        val from = (index - BEFORE_CURRENT).coerceAtLeast(0)
        val window = queue.drop(from).take(MAX_QUEUE)
        return Snapshot(window, index - from, positionMs.coerceAtLeast(0L), video)
    }

    internal fun encode(s: Snapshot): String = JSONObject()
        .put("q", JSONArray(LibraryRepository.encodeItems(s.queue)))
        .put("i", s.index)
        .put("p", s.positionMs)
        .put("v", s.video)
        .toString()

    internal fun decode(json: String?): Snapshot? {
        if (json.isNullOrEmpty()) return null
        return runCatching {
            val o = JSONObject(json)
            val queue = LibraryRepository.decodeItems(o.getJSONArray("q").toString())
            val index = o.optInt("i", 0)
            if (index !in queue.indices) null else Snapshot(queue, index, o.optLong("p", 0L), o.optBoolean("v", false))
        }.getOrNull()
    }

    @Synchronized
    fun save(mode: String, queue: List<MediaItemModel>, index: Int, positionMs: Long, video: Boolean) {
        val snapshot = snapshotOf(queue, index, positionMs, video) ?: return
        memory[mode] = snapshot
        // Incognito: kept for switching between the two apps, never written to the device.
        if (GoogleAccount.incognito.value) return
        runCatching { LibraryRepository.saveBlob("last_$mode", encode(snapshot)) }
    }

    /** Drops what is only in memory; the next [load] reads what was saved on the device. */
    @Synchronized
    fun forgetUnsaved() = memory.clear()

    /** The user closed this app's player: there is nothing to come back to. */
    @Synchronized
    fun clear(mode: String) {
        memory.remove(mode)
        runCatching { LibraryRepository.saveBlob("last_$mode", "") }
    }

    @Synchronized
    fun load(mode: String): Snapshot? =
        memory[mode] ?: decode(LibraryRepository.loadBlob("last_$mode")).also { if (it != null) memory[mode] = it }
}
