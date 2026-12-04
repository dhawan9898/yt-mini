package com.nexusstream.app.media

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Notices when playback itself is broken rather than one video: when YouTube changes something,
 * stream lookups fail for every video while lists still load. After [THRESHOLD] different videos
 * fail in a row (while online), [broken] turns true so the app can say so once, instead of every
 * video showing its own error. Any video that plays resets it.
 */
object PlaybackHealth {
    const val THRESHOLD = 3

    private val failedIds = LinkedHashSet<String>()
    private val _broken = MutableStateFlow(false)
    val broken: StateFlow<Boolean> = _broken.asStateFlow()

    /** The user closed the notice: it stays away until playback works and breaks again. */
    private var dismissed = false

    @Synchronized
    fun recordFailure(videoId: String) {
        if (videoId.isBlank()) return
        failedIds += videoId
        if (failedIds.size >= THRESHOLD && !dismissed) _broken.value = true
    }

    @Synchronized
    fun recordSuccess() {
        if (failedIds.isEmpty() && !dismissed && !_broken.value) return
        failedIds.clear()
        dismissed = false
        _broken.value = false
    }

    @Synchronized
    fun dismiss() {
        dismissed = true
        _broken.value = false
    }

    /** For tests. */
    @Synchronized
    internal fun reset() {
        failedIds.clear()
        dismissed = false
        _broken.value = false
    }
}
