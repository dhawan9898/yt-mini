package com.nexusstream.app

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Bridge between the activity (which owns picture-in-picture) and the Compose UI. */
object PipController {
    private val _isInPip = MutableStateFlow(false)
    val isInPip: StateFlow<Boolean> = _isInPip.asStateFlow()

    /** True while a video is playing (or loading) on the watch page; leaving the app then starts PiP. */
    @Volatile
    var canAutoEnter: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            onEligibilityChanged?.invoke(value)
        }

    /** Set by the activity: keeps Android's auto-enter PiP flag (Android 12+) in step with [canAutoEnter]. */
    @Volatile
    var onEligibilityChanged: ((Boolean) -> Unit)? = null

    /** Width / height of the playing video, so the picture-in-picture window matches it. */
    @Volatile
    var videoAspect: Float = 16f / 9f
        set(value) {
            if (field == value) return
            field = value
            if (canAutoEnter) onEligibilityChanged?.invoke(true)
        }

    /** Whether the video is playing, for the play / pause button inside the picture-in-picture window. */
    @Volatile
    var playing: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (canAutoEnter || _isInPip.value) onEligibilityChanged?.invoke(canAutoEnter)
        }

    /**
     * The picture-in-picture shape for a video of [aspect] (width / height), as a ratio. Close to a
     * standard shape (16:9, 9:16, 4:3, 1:1, 21:9...) it snaps to it: adaptive streaming changes the
     * picture's exact size with every quality switch (854x480 is 1.779, 1920x1080 is 1.778), and
     * each new ratio made Android reset the window to its default size, undoing the user's resize.
     * Kept within Android's limits (between 1:2.39 and 2.39:1).
     */
    fun pipRatio(aspect: Float): Pair<Int, Int> {
        val a = aspect.takeIf { it.isFinite() && it > 0f } ?: (16f / 9f)
        val standard = listOf(16 to 9, 9 to 16, 4 to 3, 3 to 4, 1 to 1, 21 to 9, 9 to 21, 2 to 1, 1 to 2, 3 to 2, 2 to 3)
        standard.minByOrNull { (w, h) -> kotlin.math.abs(w.toFloat() / h - a) / (w.toFloat() / h) }?.let { (w, h) ->
            if (kotlin.math.abs(w.toFloat() / h - a) / (w.toFloat() / h) < 0.04f) return w to h
        }
        return when {
            a > 2.39f -> 239 to 100
            a < 1f / 2.39f -> 100 to 239
            else -> (a * 100).roundToInt() to 100
        }
    }

    private fun Float.roundToInt(): Int = kotlin.math.round(this).toInt()

    /** Set by the activity; starts picture-in-picture immediately. */
    @Volatile
    var enter: (() -> Unit)? = null

    /** Emits when the PiP window is closed (swiped away / X): playback stops, as on YouTube. */
    val dismissed = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    internal fun setInPip(value: Boolean) {
        _isInPip.value = value
    }
}
