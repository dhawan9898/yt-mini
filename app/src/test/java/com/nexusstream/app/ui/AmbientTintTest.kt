package com.nexusstream.app.ui

import com.nexusstream.app.ui.components.ambientTint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AmbientTintTest {
    private fun r(c: Int) = (c shr 16) and 0xFF
    private fun g(c: Int) = (c shr 8) and 0xFF
    private fun b(c: Int) = c and 0xFF

    @Test
    fun blackPictureGivesNoGlow() {
        assertNull(ambientTint(0, 0, 0))
        assertNull(ambientTint(13, 13, 13))
    }

    @Test
    fun glowIsOpaque() {
        val c = ambientTint(120, 40, 40)!!
        assertEquals(0xFF, (c ushr 24) and 0xFF)
    }

    @Test
    fun keepsTheHueOfThePicture() {
        val red = ambientTint(150, 40, 40)!!
        assertTrue(r(red) > g(red) && r(red) > b(red))
        val green = ambientTint(40, 150, 40)!!
        assertTrue(g(green) > r(green) && g(green) > b(green))
        val blue = ambientTint(40, 40, 150)!!
        assertTrue(b(blue) > r(blue) && b(blue) > g(blue))
    }

    @Test
    fun darkScenesAreLiftedSoTheGlowShows() {
        val c = ambientTint(30, 20, 20)!!
        // Brightness is at least 45 %.
        assertTrue(maxOf(r(c), g(c), b(c)) >= (0.45f * 255).toInt() - 1)
    }

    @Test
    fun greyStaysGrey() {
        val c = ambientTint(100, 100, 100)
        assertNotNull(c)
        assertEquals(r(c!!), g(c))
        assertEquals(g(c), b(c))
    }

    @Test
    fun mutedColoursAreMadeMoreSaturated() {
        val c = ambientTint(140, 110, 100)!!
        val spread = maxOf(r(c), g(c), b(c)) - minOf(r(c), g(c), b(c))
        assertTrue("spread $spread", spread > 40)
    }
}
