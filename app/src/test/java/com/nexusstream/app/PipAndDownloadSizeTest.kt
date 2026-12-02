package com.nexusstream.app

import com.nexusstream.app.data.DownloadOption
import com.nexusstream.app.data.streamBytes
import com.nexusstream.app.data.sumBytes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PipAndDownloadSizeTest {

    // ---- picture-in-picture shape ----

    @Test
    fun qualitySwitchesKeepTheSameShape() {
        // 1080p, 720p, 480p (854x480) and 360p (640x360) all give the same 16:9 window.
        val shapes = listOf(1920f / 1080, 1280f / 720, 854f / 480, 640f / 360, 426f / 240).map { PipController.pipRatio(it) }
        assertTrue(shapes.all { it == (16 to 9) })
    }

    @Test
    fun uprightAndSquareVideosSnapToo() {
        assertEquals(9 to 16, PipController.pipRatio(1080f / 1920))
        assertEquals(9 to 16, PipController.pipRatio(480f / 854))
        assertEquals(1 to 1, PipController.pipRatio(1.01f))
        assertEquals(4 to 3, PipController.pipRatio(1.34f))
    }

    @Test
    fun unusualShapesStayWithinAndroidLimits() {
        assertEquals(239 to 100, PipController.pipRatio(3.2f))
        assertEquals(100 to 239, PipController.pipRatio(0.2f))
        assertEquals(165 to 100, PipController.pipRatio(1.65f))
    }

    @Test
    fun unknownShapeIsSixteenByNine() {
        assertEquals(16 to 9, PipController.pipRatio(Float.NaN))
        assertEquals(16 to 9, PipController.pipRatio(0f))
    }

    // ---- download sizes ----

    @Test
    fun exactLengthWins() {
        assertEquals(52_000_000L to true, streamBytes("https://x/videoplayback?clen=1", 52_000_000L, 2_000_000L, 600))
    }

    @Test
    fun lengthFromTheUrl() {
        assertEquals(31_457_280L to true, streamBytes("https://r1.googlevideo.com/videoplayback?itag=22&clen=31457280&dur=600", -1L, 0L, 0L))
    }

    @Test
    fun estimateFromBitrateAndLength() {
        // 2 Mbit/s for 10 minutes = 150 MB.
        assertEquals(150_000_000L to false, streamBytes("https://x/videoplayback", -1L, 2_000_000L, 600L))
    }

    @Test
    fun unknownWithoutAnything() {
        assertEquals(-1L to false, streamBytes("https://x/videoplayback", -1L, 0L, 600L))
    }

    @Test
    fun mergedDownloadAddsVideoAndAudio() {
        assertEquals(60L to true, sumBytes(50L to true, 10L to true))
        assertEquals(60L to false, sumBytes(50L to true, 10L to false))
        assertEquals(-1L to false, sumBytes(50L to true, -1L to false))
    }

    @Test
    fun sizeLabels() {
        assertEquals("245.0 MB", DownloadOption("720p video", "u", "mp4", true, sizeBytes = 245L * 1024 * 1024).sizeLabel)
        assertTrue(DownloadOption("720p video", "u", "mp4", true, sizeBytes = 245L * 1024 * 1024, sizeExact = false).sizeLabel.startsWith("≈ "))
        assertFalse(DownloadOption("720p video", "u", "mp4", true).sizeLabel.isNotEmpty())
    }
}
