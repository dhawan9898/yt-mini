package com.nexusstream.app.ui.components

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.nexusstream.app.R

/** Width and height, in pixels, of a video frame laid out inside a container. */
data class VideoFrame(val width: Float, val height: Float)

/**
 * The size of the video picture inside a [containerWidth] x [containerHeight] box. The picture is
 * always centered. With [fill] it covers the whole box (the overflow is cropped, no bars); without,
 * the whole picture is visible (bars appear on the sides or top / bottom as needed).
 */
fun fitVideoFrame(containerWidth: Float, containerHeight: Float, aspect: Float, fill: Boolean): VideoFrame {
    if (containerWidth <= 0f || containerHeight <= 0f || aspect <= 0f) return VideoFrame(containerWidth, containerHeight)
    val containerAspect = containerWidth / containerHeight
    val widthLimited = if (fill) aspect < containerAspect else aspect > containerAspect
    return if (widthLimited) VideoFrame(containerWidth, containerWidth / aspect)
    else VideoFrame(containerHeight * aspect, containerHeight)
}

/** Display aspect ratio of a decoded video (0 while the size is still unknown). */
fun videoAspect(size: VideoSize): Float {
    if (size.width <= 0 || size.height <= 0) return 0f
    val rotated = size.unappliedRotationDegrees == 90 || size.unappliedRotationDegrees == 270
    val w = if (rotated) size.height.toFloat() else size.width * size.pixelWidthHeightRatio
    val h = if (rotated) size.width * size.pixelWidthHeightRatio else size.height.toFloat()
    return w / h
}

/**
 * One player can draw into only one surface. Several [VideoSurface]s can be on screen at once (the
 * watch page fading in while the home screen's floating player fades out, the fullscreen layout
 * over the page), so the most recently shown one owns the picture and hands it back when it leaves.
 */
private object SurfaceOwners {
    val stack = mutableStateListOf<Any>()
}

/**
 * The picture of [player], laid out by this composable and not by the platform: it is sized from the
 * video's real aspect ratio, centered in its box and clipped to it. [fill] crops to cover the box;
 * otherwise the whole picture is shown. Until the first frame's size is known it assumes
 * [placeholderAspect] (16:9 unless the caller knows better, e.g. 9:16 for Shorts).
 * A TextureView surface is used, so Compose controls drawn above always stay above the picture.
 */
@OptIn(UnstableApi::class)
@Composable
fun VideoSurface(
    player: Player,
    fill: Boolean,
    modifier: Modifier = Modifier,
    placeholderAspect: Float = 16f / 9f,
    /** Upright videos cover the box (Shorts); wider ones keep [fill]. */
    fillWhenPortrait: Boolean = false,
    /**
     * Normally one surface at a time shows the shared player (the newest takes it). Shorts give
     * every page its own player, so they all draw theirs at once.
     */
    exclusive: Boolean = true,
    /**
     * What shows around the picture (letterbox bars). Ambient mode passes Transparent so its glow,
     * drawn behind, colours the bars; opaque black used to hide the glow completely.
     */
    background: Color = Color.Black
) {
    var size by remember(player) { mutableStateOf(player.videoSize) }
    // A 360° video (its stream carries spherical metadata) is drawn on Media3's spherical surface.
    var spherical by remember(player) { mutableStateOf(isSpherical(player)) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                size = videoSize
                spherical = isSpherical(player)
            }

            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                spherical = isSpherical(player)
            }

            // A new video must not inherit the previous one's shape (a short briefly shown as a small
            // landscape window, then jumping to full screen): use the placeholder until its size is known.
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                size = VideoSize.UNKNOWN
            }
        }
        player.addListener(listener)
        size = player.videoSize
        onDispose { player.removeListener(listener) }
    }
    val token = remember { Any() }
    DisposableEffect(token, exclusive) {
        if (exclusive) SurfaceOwners.stack.add(token)
        onDispose { SurfaceOwners.stack.remove(token) }
    }
    val owner by remember { derivedStateOf { !exclusive || SurfaceOwners.stack.lastOrNull() === token } }

    // Keeping the screen awake is done once for the whole window (NexusApp), from the player state.
    val captionScale by com.nexusstream.app.data.AppSettings.captionScale.collectAsState()
    val captionBackground by com.nexusstream.app.data.AppSettings.captionBackground.collectAsState()

    if (spherical && owner) {
        SphericalVideo(player, modifier.clipToBounds().background(Color.Black))
        return
    }
    // Previews and screenshot tests can't create the platform video view: a stand-in frame.
    if (androidx.compose.ui.platform.LocalInspectionMode.current) {
        Box(
            modifier = modifier.clipToBounds().background(
                androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF2E5E3A), Color(0xFF7A6A2A), Color(0xFF2A4E6A)))
            )
        )
        return
    }

    BoxWithConstraints(modifier = modifier.clipToBounds().background(background)) {
        val density = LocalDensity.current
        val containerWidth = with(density) { maxWidth.toPx() }
        val containerHeight = with(density) { maxHeight.toPx() }
        val aspect = videoAspect(size).takeIf { it > 0f } ?: placeholderAspect
        val frame = fitVideoFrame(containerWidth, containerHeight, aspect, fill || (fillWhenPortrait && aspect < 0.8f))
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .requiredSize(
                    with(density) { frame.width.toDp() },
                    with(density) { frame.height.toDp() }
                )
        ) {
            AndroidView(
                factory = { ctx ->
                    (LayoutInflater.from(ctx).inflate(R.layout.view_player_texture, null, false) as PlayerView).apply {
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        // The box is already the exact shape of the picture, so the view just fills it.
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                    }
                },
                update = { view ->
                    view.subtitleView?.let { subs ->
                        subs.setFractionalTextSize(androidx.media3.ui.SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * captionScale)
                        subs.setApplyEmbeddedStyles(false)
                        subs.setStyle(captionStyle(captionBackground))
                    }
                    val texture = view.videoSurfaceView as? android.view.TextureView
                    if (owner) {
                        if (exclusive) FrameGrabber.view = texture
                        if (view.player !== player) view.player = player
                    } else {
                        FrameGrabber.clear(texture)
                        if (view.player != null) view.player = null
                    }
                },
                onRelease = { view ->
                    (view.videoSurfaceView as? android.view.TextureView)?.let { FrameGrabber.clear(it) }
                    view.player = null
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * True when the playing video is a 360° picture: the decoder's own input format (which carries the
 * container's spherical metadata, also for DASH) or the selected track says so.
 */
@OptIn(UnstableApi::class)
internal fun isSpherical(player: Player): Boolean =
    (player as? androidx.media3.exoplayer.ExoPlayer)?.videoFormat?.projectionData != null || isSpherical(player.currentTracks)

/** True when the selected video track is a 360° (spherical / mesh-projected) picture. */
@OptIn(UnstableApi::class)
internal fun isSpherical(tracks: androidx.media3.common.Tracks): Boolean = tracks.groups.any { group ->
    group.type == androidx.media3.common.C.TRACK_TYPE_VIDEO && group.isSelected &&
        (0 until group.length).any { i -> group.isTrackSelected(i) && group.getTrackFormat(i).projectionData != null }
}

/**
 * The picture of a 360° video on Media3's spherical GL surface: the phone's motion sensors turn the
 * view (look around by turning the phone), and it fills its box. The surface is resumed while shown
 * and paused when it leaves, so the sensors only run while it is on screen.
 */
@OptIn(UnstableApi::class)
@Composable
private fun SphericalVideo(player: Player, modifier: Modifier) {
    AndroidView(
        factory = { ctx ->
            (LayoutInflater.from(ctx).inflate(R.layout.view_player_spherical, null, false) as PlayerView).apply {
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                this.player = player
                onResume()
            }
        },
        update = { view -> if (view.player !== player) view.player = player },
        onRelease = { view ->
            view.onPause()
            view.player = null
        },
        modifier = modifier
    )
}

/** Caption look from the settings: white text on nothing (outlined), a translucent or an opaque box. */
@OptIn(UnstableApi::class)
private fun captionStyle(background: Int): androidx.media3.ui.CaptionStyleCompat {
    val box = when (background) {
        0 -> android.graphics.Color.TRANSPARENT
        2 -> android.graphics.Color.BLACK
        else -> android.graphics.Color.argb(0xBF, 0, 0, 0)
    }
    return androidx.media3.ui.CaptionStyleCompat(
        android.graphics.Color.WHITE,
        box,
        android.graphics.Color.TRANSPARENT,
        if (background == 0) androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE else androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_NONE,
        android.graphics.Color.BLACK,
        null
    )
}

/**
 * The picture currently on screen, for ambient mode: it samples a tiny copy of the frame
 * (TextureView keeps the last frame, so this is cheap) to tint the glow around the player.
 * Uses a WeakReference to avoid leaking the host Activity/View context.
 */
object FrameGrabber {
    @Volatile
    private var viewRef: java.lang.ref.WeakReference<android.view.TextureView>? = null

    var view: android.view.TextureView?
        get() = viewRef?.get()
        set(value) {
            viewRef = if (value != null) java.lang.ref.WeakReference(value) else null
        }

    fun clear(target: android.view.TextureView? = null) {
        val current = viewRef?.get()
        if (target == null || current === target) {
            viewRef = null
            ambient.value = null
            ambientFrame.value = null
        }
    }

    /** The last sampled colour (ARGB), shared by the glow and the watch page background. */
    val ambient = kotlinx.coroutines.flow.MutableStateFlow<Int?>(null)

    /**
     * A tiny copy of the current picture (32 x 18). Stretched and blurred, it fills the bars beside
     * a video in fullscreen with the video's own colours, side by side, as ambient mode does.
     */
    val ambientFrame = kotlinx.coroutines.flow.MutableStateFlow<androidx.compose.ui.graphics.ImageBitmap?>(null)

    private const val FRAME_W = 32
    private const val FRAME_H = 18

    /**
     * The colour of a video's thumbnail, the same way as a frame: the glow has a colour the moment
     * the watch page opens (and for audio-only playback or when the frame can't be read), and the
     * real picture takes over as soon as it is sampled.
     */
    suspend fun thumbnailColor(context: android.content.Context, url: String): Int? {
        if (url.isBlank()) return null
        val request = coil.request.ImageRequest.Builder(context)
            .data(url)
            .size(32, 18)
            .allowHardware(false)
            .build()
        val drawable = runCatching { coil.Coil.imageLoader(context).execute(request).drawable }.getOrNull() ?: return null
        val source = (drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap ?: return null
        val small = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            runCatching {
                val scaled = android.graphics.Bitmap.createScaledBitmap(source, FRAME_W, FRAME_H, true)
                // Same size already: createScaledBitmap hands back Coil's cached bitmap itself, which
                // must not be kept or changed. Work on a copy.
                if (scaled === source) source.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else scaled
            }.getOrNull()
        } ?: return null
        // A new video: its thumbnail fills the fullscreen bars until its first frame is sampled.
        ambientFrame.value = small.asImageBitmapSafe()
        return averageOf(small)
    }

    /** The average colour of the current frame, computed off the main thread. */
    suspend fun averageColor(): Int? {
        // TextureView may only be touched on the main thread: reading it from a background thread
        // raced with the view being detached (leaving the watch page) and could crash natively.
        // The 16x9 copy is tiny; only the colour maths runs in the background.
        val bmp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
            val v = view ?: return@withContext null
            if (!v.isAvailable || !v.isAttachedToWindow) return@withContext null
            runCatching { v.getBitmap(FRAME_W, FRAME_H) }.getOrNull()
        } ?: return null
        val color = averageOf(bmp)
        // A black frame (fade, scene cut) keeps the previous picture in the bars too.
        if (color != null) ambientFrame.value = bmp.asImageBitmapSafe()
        return color
    }

    private fun android.graphics.Bitmap.asImageBitmapSafe(): androidx.compose.ui.graphics.ImageBitmap? =
        runCatching { asImageBitmap() }.getOrNull()

    private suspend fun averageOf(bmp: android.graphics.Bitmap): Int? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
        var r = 0L; var g = 0L; var b = 0L
        var n = 0
        for (y in 0 until bmp.height) for (x in 0 until bmp.width) {
            val c = bmp.getPixel(x, y)
            r += android.graphics.Color.red(c); g += android.graphics.Color.green(c); b += android.graphics.Color.blue(c)
            n++
        }
        // Not recycled: the same tiny bitmap is shown in the fullscreen bars (it is 2 KB).
        if (n == 0) return@withContext null
        ambientTint((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
    }
}

/**
 * The glow colour for a picture whose average colour is [red], [green], [blue] (0-255), as opaque
 * ARGB; null for a (nearly) black picture, which says nothing about the video (fade-ins, letterbox).
 * An average of a whole picture is muddy, so saturation is lifted and brightness kept in a range
 * that reads as light. Plain Kotlin (no android.graphics.Color), so it is unit-tested.
 */
fun ambientTint(red: Int, green: Int, blue: Int): Int? {
    if (red + green + blue < 3 * 14) return null
    val r = red / 255f; val g = green / 255f; val b = blue / 255f
    val max = maxOf(r, g, b); val min = minOf(r, g, b)
    val delta = max - min
    var hue = when {
        delta == 0f -> 0f
        max == r -> 60f * (((g - b) / delta) % 6f)
        max == g -> 60f * (((b - r) / delta) + 2f)
        else -> 60f * (((r - g) / delta) + 4f)
    }
    if (hue < 0f) hue += 360f
    var saturation = if (max == 0f) 0f else delta / max
    if (saturation > 0.08f) saturation = (saturation * 1.35f + 0.05f).coerceAtMost(1f)
    val value = max.coerceIn(0.45f, 0.95f)
    // HSV -> RGB
    val c = value * saturation
    val x = c * (1 - kotlin.math.abs((hue / 60f) % 2f - 1))
    val m = value - c
    val (r1, g1, b1) = when ((hue / 60f).toInt().coerceIn(0, 5)) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    fun channel(v: Float) = ((v + m) * 255f).roundToIntSafe()
    return (0xFF shl 24) or (channel(r1) shl 16) or (channel(g1) shl 8) or channel(b1)
}

private fun Float.roundToIntSafe(): Int = kotlin.math.round(this).toInt().coerceIn(0, 255)
