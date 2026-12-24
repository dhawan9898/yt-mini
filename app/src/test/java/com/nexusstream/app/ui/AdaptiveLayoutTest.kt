package com.nexusstream.app.ui

import com.nexusstream.app.ui.components.SONG_CELL_MIN_DP
import com.nexusstream.app.ui.components.VIDEO_CELL_MIN_DP
import com.nexusstream.app.ui.components.gridColumnsFor
import com.nexusstream.app.ui.components.isShortWide
import com.nexusstream.app.ui.components.isTwoPane
import com.nexusstream.app.ui.components.roundUpToRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The window-size rules behind the tablet layouts; phones must always get the single column. */
class AdaptiveLayoutTest {

    @Test fun phonesHeldUprightKeepOneColumn() {
        listOf(360, 393, 411, 440, 599).forEach { width ->
            assertEquals("width $width", 1, gridColumnsFor(width, VIDEO_CELL_MIN_DP))
            assertEquals("width $width", 1, gridColumnsFor(width, SONG_CELL_MIN_DP))
        }
    }

    @Test fun tabletsGetAGridOfCards() {
        assertEquals(2, gridColumnsFor(800, VIDEO_CELL_MIN_DP))   // 10" tablet upright
        assertEquals(3, gridColumnsFor(1200, VIDEO_CELL_MIN_DP))  // 10" tablet sideways, beside the rail
        assertEquals(4, gridColumnsFor(2560, VIDEO_CELL_MIN_DP))  // never more than four
        assertEquals(1, gridColumnsFor(620, VIDEO_CELL_MIN_DP))   // a narrow split-screen window
    }

    @Test fun twoPanesOnlyOnATabletHeldSideways() {
        assertTrue(isTwoPane(1280, 800, 800))   // tablet sideways
        assertTrue(isTwoPane(882, 720, 720))    // unfolded foldable sideways
        assertFalse(isTwoPane(800, 1280, 800))  // tablet upright
        assertFalse(isTwoPane(900, 1280, 900))  // big tablet upright
        assertFalse(isTwoPane(891, 411, 411))   // phone sideways: fullscreen video instead
        assertFalse(isTwoPane(640, 800, 640))   // half of a tablet in split screen
    }

    @Test fun aPhoneHeldSidewaysIsShortAndWide() {
        assertTrue(isShortWide(800, 360))
        assertTrue(isShortWide(891, 411))
        assertFalse(isShortWide(360, 800))   // the same phone upright
        assertFalse(isShortWide(1280, 800))  // tablet sideways
    }

    @Test fun shelvesStartOnAFreshRow() {
        assertEquals(2, roundUpToRow(2, 1))
        assertEquals(3, roundUpToRow(2, 3))
        assertEquals(6, roundUpToRow(6, 3))
        assertEquals(12, roundUpToRow(10, 3))
        assertEquals(4, roundUpToRow(3, 2))
    }
}
