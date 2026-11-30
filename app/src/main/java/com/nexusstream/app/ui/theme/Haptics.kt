package com.nexusstream.app.ui.theme

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import com.nexusstream.app.data.AppSettings
import java.lang.ref.WeakReference

/**
 * The app's vibration feedback in one place, so it feels the same everywhere and can be switched
 * off in Settings. It follows the system's own touch-feedback setting too.
 *
 *  - [tap]: a finished tap on anything pressable (sent by the app-wide press indication)
 *  - [tick]: a step in a choice or a seek (tabs, double-tap seek, scrubbing)
 *  - [confirm]: something changed for real (switching between YouTube and YT Music, a toggle)
 *  - [heavy]: a long press
 */
object Haptics {
    private var anchor: WeakReference<View>? = null

    /** The window's root view, which every vibration is sent through. */
    fun attach(view: View) { anchor = WeakReference(view) }
    fun detach(view: View) { if (anchor?.get() === view) anchor = null }

    private var lastMs = 0L

    private fun fire(constant: Int) {
        if (!AppSettings.hapticsEnabled.value) return
        // One tap can be seen by several press effects at once (scale and highlight): vibrate once.
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastMs < 60L) return
        lastMs = now
        val view = anchor?.get() ?: return
        runCatching { view.performHapticFeedback(constant) }
    }

    fun tap() = fire(HapticFeedbackConstants.VIRTUAL_KEY)
    fun tick() = fire(HapticFeedbackConstants.CLOCK_TICK)
    fun confirm() = fire(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS)
    fun heavy() = fire(HapticFeedbackConstants.LONG_PRESS)
}
