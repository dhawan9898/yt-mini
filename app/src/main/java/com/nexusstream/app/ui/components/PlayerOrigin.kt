package com.nexusstream.app.ui.components

import androidx.compose.ui.geometry.Rect

/**
 * Where the tapped thumbnail was on screen, so the player can grow out of it the way YouTube's
 * does instead of rising from the bottom. A card sets it on tap; the player sheet takes it as it
 * opens. Ignored when stale (the video started some other way).
 */
object PlayerOrigin {
    private const val FRESH_MS = 1_000L

    private var bounds: Rect? = null
    private var setAt = 0L

    /** Where the mini player (dock, page bar or floating window) was last: the player folds back to it. */
    var rest: Rect? = null

    fun set(rect: Rect?) {
        bounds = rect?.takeIf { it.width > 0f && it.height > 0f }
        setAt = System.currentTimeMillis()
    }

    /** The thumbnail's bounds (root coordinates) if one was tapped just now; clears it. */
    fun take(now: Long = System.currentTimeMillis()): Rect? {
        val rect = bounds?.takeIf { now - setAt <= FRESH_MS }
        bounds = null
        return rect
    }
}
