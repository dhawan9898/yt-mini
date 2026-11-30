package com.nexusstream.app.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EqPresetsTest {
    @Test
    fun fiveBandsMapOneToOne() {
        val levels = EqPresets.bandLevels(listOf(6f, 4f, 0f, 0f, -2f), 5, -1500, 1500)
        assertEquals(listOf(600, 400, 0, 0, -200), levels)
    }

    @Test
    fun otherBandCountsInterpolateAndKeepTheEnds() {
        val levels = EqPresets.bandLevels(listOf(0f, 0f, 0f, 0f, 6f), 3, -1500, 1500)
        assertEquals(3, levels.size)
        assertEquals(0, levels.first())
        assertEquals(600, levels.last())
    }

    @Test
    fun levelsStayInsideTheDeviceRange() {
        assertEquals(listOf(1000, 1000), EqPresets.bandLevels(listOf(12f, 12f), 2, -1000, 1000))
        assertTrue(EqPresets.bandLevels(emptyList(), 5, -1500, 1500).isEmpty())
    }

    @Test
    fun customGainsArePaddedAndLimited() {
        assertEquals(listOf(12f, 0f, 0f, 0f, 0f), EqPresets.gainsFor(EqPresets.CUSTOM, listOf(40f)))
        assertEquals(listOf(0f, 0f, 0f, 0f, 0f), EqPresets.gainsFor("Flat", listOf(5f)))
    }

    @Test
    fun fadeOutsAtTheEndAndInAtTheStart() {
        assertEquals(1f, EqPresets.fadeFactor(60_000, 200_000, 5_000, true), 0.001f)
        assertEquals(0.5f, EqPresets.fadeFactor(197_500, 200_000, 5_000, true), 0.001f)
        assertEquals(1f, EqPresets.fadeFactor(197_500, 200_000, 5_000, false), 0.001f)
        assertEquals(0.4f, EqPresets.fadeFactor(2_000, 200_000, 5_000, true), 0.001f)
        assertEquals(1f, EqPresets.fadeFactor(1_000, 200_000, 0, true), 0.001f)
    }
}
