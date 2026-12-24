package com.nexusstream.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/**
 * Videos watched to the end (here, or on any device as YouTube's red bar shows), for "Hide
 * watched videos" and the full progress bar under their thumbnails. [WatchPositions] forgets a
 * finished video's place, so finishing is remembered here. Kept on this device.
 */
object WatchedVideos {
    private const val KEY = "watched_videos"
    internal const val MAX_ENTRIES = 3000

    private val _ids = MutableStateFlow<Set<String>>(emptySet())
    private var loaded = false

    /** The watched ids. Empty until something calls [isWatched] or [ensureLoaded]. */
    val ids: StateFlow<Set<String>> = _ids.asStateFlow()

    /** Reads the saved list once (screens call it before collecting [ids]). */
    fun ensureLoaded() {
        load()
    }

    @Synchronized
    private fun load(): Set<String> {
        if (!loaded) {
            _ids.value = all().keys().asSequence().toSet()
            // Not before the library is open: the empty answer would replace the saved list.
            loaded = LibraryRepository.canRead
        }
        return _ids.value
    }

    private var cache: JSONObject? = null

    @Synchronized
    private fun all(): JSONObject =
        cache ?: runCatching { JSONObject(LibraryRepository.loadBlob(KEY) ?: "{}") }.getOrDefault(JSONObject())
            .also { if (LibraryRepository.canRead) cache = it }

    fun isWatched(videoId: String): Boolean = videoId in load()

    @Synchronized
    fun markFinished(videoId: String) {
        if (videoId.isBlank() || GoogleAccount.incognito.value) return
        if (videoId in load()) return
        val updated = add(all(), videoId, System.currentTimeMillis())
        cache = updated
        _ids.value = updated.keys().asSequence().toSet()
        LibraryRepository.saveBlob(KEY, updated.toString())
    }

    /** Forgets that these were watched (clearing the watch history). */
    @Synchronized
    fun removeAll(videoIds: Collection<String>) {
        val known = load()
        val gone = videoIds.filter { it in known }
        if (gone.isEmpty()) return
        val updated = all()
        gone.forEach { updated.remove(it) }
        cache = updated
        _ids.value = updated.keys().asSequence().toSet()
        LibraryRepository.saveBlob(KEY, updated.toString())
    }

    @Synchronized
    fun clear() {
        cache = JSONObject()
        loaded = true
        _ids.value = emptySet()
        LibraryRepository.saveBlob(KEY, "{}")
    }

    /** [all] with [videoId] added, the oldest dropped past [MAX_ENTRIES]. */
    internal fun add(all: JSONObject, videoId: String, now: Long): JSONObject {
        all.put(videoId, now)
        if (all.length() > MAX_ENTRIES) {
            all.keys().asSequence().toList()
                .sortedBy { all.optLong(it, 0L) }
                .take(all.length() - MAX_ENTRIES)
                .forEach { all.remove(it) }
        }
        return all
    }

    /** [items] without the watched ones. */
    fun <T> withoutWatched(items: List<T>, id: (T) -> String, watched: Set<String>): List<T> =
        if (watched.isEmpty()) items else items.filterNot { id(it) in watched }
}
