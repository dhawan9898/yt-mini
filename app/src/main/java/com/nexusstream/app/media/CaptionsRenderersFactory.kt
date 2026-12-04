package com.nexusstream.app.media

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory

/**
 * The renderers, with caption decoding switched on for side-loaded caption files.
 *
 * Captions are added as a separate source (a WebVTT / TTML file next to the streams). Since
 * Media3 1.4 the caption renderer refuses such raw caption samples unless "legacy decoding" is
 * enabled, and it refuses by throwing, which stopped the whole video with FAILED_RUNTIME_CHECK
 * whenever captions were on (only some videos: those that start with captions).
 */
@OptIn(UnstableApi::class)
internal class CaptionsRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildTextRenderers(
        context: Context,
        output: androidx.media3.exoplayer.text.TextOutput,
        outputLooper: android.os.Looper,
        extensionRendererMode: Int,
        out: java.util.ArrayList<androidx.media3.exoplayer.Renderer>
    ) {
        super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, out)
        out.filterIsInstance<androidx.media3.exoplayer.text.TextRenderer>().forEach { it.experimentalSetLegacyDecodingEnabled(true) }
    }

    /** Only the caption renderers, for tests. */
    internal fun captionRenderers(context: Context, looper: android.os.Looper): List<androidx.media3.exoplayer.Renderer> =
        java.util.ArrayList<androidx.media3.exoplayer.Renderer>().also { buildTextRenderers(context, { _ -> }, looper, EXTENSION_RENDERER_MODE_OFF, it) }
}
