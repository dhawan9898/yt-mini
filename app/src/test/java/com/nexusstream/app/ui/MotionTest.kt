package com.nexusstream.app.ui

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import com.nexusstream.app.ui.components.ExpandFrame
import com.nexusstream.app.ui.components.foldAfterScroll
import com.nexusstream.app.ui.components.tabNearness
import com.nexusstream.app.ui.theme.contrastRatio
import com.nexusstream.app.ui.theme.readableOn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionTest {
    private val screen = Size(1080f, 2400f)
    private val dock = Rect(30f, 2000f, 1050f, 2170f)

    @Test
    fun thePlayerStartsExactlyOnWhatWasTouchedAndEndsFullScreen() {
        val start = ExpandFrame(dock, screen, 0f)
        assertEquals(30f, start.x, 0.01f)
        assertEquals(2000f, start.y, 0.01f)
        assertEquals(1020f, screen.width * start.scale, 0.01f)
        assertEquals("visible height on screen", 170f, start.height * start.scale, 0.01f)
        val end = ExpandFrame(dock, screen, 1f)
        assertEquals(0f, end.x, 0f); assertEquals(0f, end.y, 0f)
        assertEquals(1f, end.scale, 0f); assertEquals(2400f, end.height, 0.01f)
    }

    @Test
    fun theDockPillNeverChangesTheTotalWidthOfTheTabs() {
        // One tab closes exactly as much as the next opens, wherever the pill is between them.
        var p = 0f
        while (p <= 3f) {
            assertEquals(1f, (0..3).sumOf { tabNearness(p, it).toDouble() }.toFloat(), 0.001f)
            p += 0.1f
        }
    }

    @Test
    fun theHeaderFoldsWithTheListAndOpensAtTheTop() {
        assertEquals(0.5f, foldAfterScroll(0f, consumedY = -50f, leftoverY = 0f, rowHeight = 100f), 0.001f)
        assertEquals(1f, foldAfterScroll(0.8f, consumedY = -500f, leftoverY = 0f, rowHeight = 100f), 0f)
        assertEquals(0.4f, foldAfterScroll(1f, consumedY = 60f, leftoverY = 0f, rowHeight = 100f), 0.001f)
        assertEquals("pulled past the top", 0f, foldAfterScroll(1f, consumedY = 0f, leftoverY = 5f, rowHeight = 100f), 0f)
    }

    @Test
    fun theArtworkColourStaysReadableAsText() {
        val dark = Color(0xFF0B0C10); val light = Color(0xFFF7F7F9)
        for (tint in listOf(Color(0xFF14143C), Color(0xFFFFF59D), Color(0xFF3FA34D), Color(0xFFFF6A55), Color.Black, Color.White)) {
            assertTrue(contrastRatio(readableOn(tint, dark), dark) >= 4.5f)
            assertTrue(contrastRatio(readableOn(tint, light), light) >= 4.5f)
        }
    }
}
