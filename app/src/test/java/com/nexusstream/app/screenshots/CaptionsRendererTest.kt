package com.nexusstream.app.screenshots

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.text.TextRenderer
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.nexusstream.app.media.CaptionsRenderersFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The bug behind "This video couldn't be played (Error: FAILED_RUNTIME_CHECK)" on videos that start
 * with captions: Media3's caption renderer refuses side-loaded WebVTT / TTML by throwing. Runs in
 * Paparazzi's Android environment so the real renderers are built (no device needed).
 */
class CaptionsRendererTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    private val looper get() = android.os.Looper.getMainLooper()

    /** Media3's own caption renderer, as a plain DefaultRenderersFactory builds it. */
    private fun plainTextRenderer(): TextRenderer {
        val out = java.util.ArrayList<androidx.media3.exoplayer.Renderer>()
        object : DefaultRenderersFactory(paparazzi.context) {
            fun build() = buildTextRenderers(paparazzi.context, { _ -> }, looper, EXTENSION_RENDERER_MODE_OFF, out)
        }.build()
        return out.filterIsInstance<TextRenderer>().single()
    }

    private fun appTextRenderer(): TextRenderer =
        CaptionsRenderersFactory(paparazzi.context).captionRenderers(paparazzi.context, looper).filterIsInstance<TextRenderer>().single()

    /** Runs the renderer's own check for a stream of [mimeType] samples (what happens when captions start). */
    private fun accepts(renderer: TextRenderer, mimeType: String): Boolean {
        TextRenderer::class.java.getDeclaredField("streamFormat").apply { isAccessible = true }
            .set(renderer, Format.Builder().setSampleMimeType(mimeType).build())
        val check = TextRenderer::class.java.getDeclaredMethod("assertLegacyDecodingEnabledIfRequired").apply { isAccessible = true }
        return try {
            check.invoke(renderer)
            true
        } catch (e: java.lang.reflect.InvocationTargetException) {
            if (e.cause !is IllegalStateException) throw e
            false
        }
    }

    @Test
    fun plainRenderersRefuseCaptionFilesWhichWasTheBug() {
        val renderer = plainTextRenderer()
        // Without the fix this is exactly the IllegalStateException that stopped the video.
        assertEquals(false, accepts(renderer, MimeTypes.TEXT_VTT))
    }

    @Test
    fun theAppsRenderersPlayCaptionFiles() {
        val renderer = appTextRenderer()
        assertTrue("WebVTT captions", accepts(renderer, MimeTypes.TEXT_VTT))
        assertTrue("TTML captions", accepts(renderer, MimeTypes.APPLICATION_TTML))
    }
}
