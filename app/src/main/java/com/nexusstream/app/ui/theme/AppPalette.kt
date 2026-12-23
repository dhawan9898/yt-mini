package com.nexusstream.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.nexusstream.app.data.ThemeMode

/** The app's surface and text colours for one theme. */
@Immutable
class AppPalette(
    val isDark: Boolean,
    val background: Color,
    val musicBackground: Color,
    val chip: Color,
    val musicChip: Color,
    /** Mini player, sheets and dialogs. */
    val surface: Color,
    val divider: Color,
    val text: Color,
    val textSecondary: Color,
    /** Text on a filled button drawn in [text] colour (white pill with black text, and inverted). */
    val onInverse: Color,
    /** The one accent: links, "new" dots and dialog actions. */
    val accent: Color,
    /** Errors and failed checks. */
    val danger: Color,
    /** Tint laid over the blurred backdrop of glass surfaces. */
    val glassTint: Color,
    /** Glass without blur (Android 11 and older): nearly opaque so text stays readable. */
    val glassFallback: Color,
    /** The bright edge of glass where light catches it. */
    val glassRim: Color,
    /** The faint top sheen of glass. */
    val glassHighlight: Color
)

// Ink and paper: a near-black with a trace of blue, and a soft off-white. The neutrals stay quiet
// because the colour comes from LiveTint, i.e. from what is playing. YouTube Music is always dark.
val DarkPalette = AppPalette(
    isDark = true,
    background = Color(0xFF0B0C10),
    musicBackground = Color(0xFF08080B),
    chip = Color(0xFF1E2027),
    musicChip = Color(0xFF1B1B21),
    surface = Color(0xFF181A20),
    divider = Color(0xFF2E313A),
    text = Color(0xFFF4F5F7),
    textSecondary = Color(0xFFA3A7B3),
    onInverse = Color(0xFF0B0C10),
    accent = Color(0xFF3EA6FF),
    danger = Color(0xFFFF4E45),
    glassTint = Color(0xFF14161C).copy(alpha = 0.62f),
    glassFallback = Color(0xFF16181E).copy(alpha = 0.95f),
    glassRim = Color.White.copy(alpha = 0.14f),
    glassHighlight = Color.White.copy(alpha = 0.06f)
)

val LightPalette = AppPalette(
    isDark = false,
    background = Color(0xFFF7F7F9),
    // YouTube Music has no light theme: this is only used if something reads it on the light side.
    musicBackground = Color(0xFF08080B),
    chip = Color(0xFFE9EAEE),
    musicChip = Color(0xFF1B1B21),
    surface = Color(0xFFFFFFFF),
    divider = Color(0xFFDDDFE5),
    text = Color(0xFF12131A),
    textSecondary = Color(0xFF5A5E6B),
    onInverse = Color(0xFFFFFFFF),
    accent = Color(0xFF065FD4),
    danger = Color(0xFFCC0000),
    glassTint = Color(0xFFFFFFFF).copy(alpha = 0.66f),
    glassFallback = Color(0xFFFFFFFF).copy(alpha = 0.96f),
    glassRim = Color.White.copy(alpha = 0.85f),
    glassHighlight = Color.White.copy(alpha = 0.45f)
)

/** The palette in use. Compose state, so anything that reads a colour recomposes on a theme change. */
object ThemeState {
    var palette: AppPalette by mutableStateOf(DarkPalette)
    /** Sheets and dialogs can blur the app behind them (Android 12+ with cross-window blur on). */
    var windowBlur: Boolean by mutableStateOf(false)
    /**
     * Glass style (Settings): true = clear liquid glass (see-through tiles and bars with a bright
     * rim), false = frosted glass (nearly opaque, heavily blurred, calmer to read).
     */
    var clearGlass: Boolean by mutableStateOf(true)
}

/** YouTube follows the theme setting; YouTube Music is always dark, like the real app ([musicSide]). */
fun paletteFor(mode: ThemeMode, systemDark: Boolean, musicSide: Boolean = false): AppPalette = if (musicSide) DarkPalette else when (mode) {
    ThemeMode.LIGHT -> LightPalette
    ThemeMode.DARK -> DarkPalette
    ThemeMode.SYSTEM -> if (systemDark) DarkPalette else LightPalette
}
