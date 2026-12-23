package com.nexusstream.app.ui.theme

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nexusstream.app.ui.components.ambientTint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The app is lit by what is playing: the selected tab, links, the dock's progress line and a soft
 * glow at the top of Home take their colour from the current thumbnail or cover. With nothing
 * playing it rests on [Ember].
 */
object LiveTint {
    /** The resting accent. */
    val Ember = Color(0xFFFF6A55)

    /** The raw colour of what is playing (or [Ember]): for glows and fills. */
    var color: Color by mutableStateOf(Ember)
        internal set

    /** [color] made readable as text or an icon on the current theme's background. */
    val readable: Color get() = ThemeState.palette.let { readableOn(color, it.background) }
}

/** WCAG contrast ratio of two opaque colours (1..21). */
fun contrastRatio(a: Color, b: Color): Float {
    val la = a.luminance() + 0.05f
    val lb = b.luminance() + 0.05f
    return if (la > lb) la / lb else lb / la
}

/** [tint] moved toward white (on dark) or black (on light) just far enough to read on [background]. */
fun readableOn(tint: Color, background: Color, minContrast: Float = 4.5f): Color {
    val towards = if (background.luminance() < 0.5f) Color.White else Color.Black
    var step = 0f
    while (step < 1f) {
        val c = lerp(tint, towards, step)
        if (contrastRatio(c, background) >= minContrast) return c
        step += 0.05f
    }
    return towards
}

/** Keeps [LiveTint] on the colour of [artworkUrl] (null when nothing plays). Call once, in the app shell. */
@Composable
fun FollowArtworkTint(artworkUrl: String?) {
    val context = LocalContext.current
    LaunchedEffect(artworkUrl) {
        LiveTint.color = artworkUrl?.takeIf { it.isNotBlank() }?.let { artworkColor(context, it) } ?: LiveTint.Ember
    }
}

/** The lifted average colour of a picture; null when it can't be loaded or is nearly black. */
private suspend fun artworkColor(context: android.content.Context, url: String): Color? {
    val request = coil.request.ImageRequest.Builder(context).data(url).size(32, 18).allowHardware(false).build()
    val drawable = runCatching { coil.Coil.imageLoader(context).execute(request).drawable }.getOrNull()
    val source = (drawable as? BitmapDrawable)?.bitmap ?: return null
    return withContext(Dispatchers.Default) {
        runCatching {
            // One pixel, filtered down in the background: the average of the picture. A copy, because
            // the source belongs to Coil's cache.
            val small = Bitmap.createScaledBitmap(source, 8, 8, true)
            var r = 0; var g = 0; var b = 0
            for (y in 0 until 8) for (x in 0 until 8) {
                val c = small.getPixel(x, y)
                r += android.graphics.Color.red(c); g += android.graphics.Color.green(c); b += android.graphics.Color.blue(c)
            }
            ambientTint(r / 64, g / 64, b / 64)?.let { Color(it) }
        }.getOrNull()
    }
}

/** [LiveTint.color], gliding to each new colour. Read it while drawing, so a change costs no recomposition. */
@Composable
fun animatedTint(): State<Color> = animateColorAsState(LiveTint.color, tween(900), label = "LiveTint")

/** A soft pool of the live colour at the top of a page, under the header. */
@Composable
fun Modifier.auraBackground(strength: Float = 1f): Modifier {
    val tint = animatedTint()
    val dark = ThemeState.palette.isDark
    return drawBehind {
        val c = tint.value
        val a = (if (dark) 0.22f else 0.14f) * strength
        drawRect(
            Brush.radialGradient(
                listOf(c.copy(alpha = a), c.copy(alpha = a * 0.35f), c.copy(alpha = 0f)),
                // On a tablet: one pool in the middle, clear of the side rail, not a wash over the page.
                center = Offset(size.width * (if (size.width > 600.dp.toPx()) 0.5f else 0.22f), 0f),
                radius = minOf(size.width * 1.05f, 460.dp.toPx())
            )
        )
    }
}
