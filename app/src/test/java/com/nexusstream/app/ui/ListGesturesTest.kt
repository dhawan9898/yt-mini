package com.nexusstream.app.ui

import com.nexusstream.app.ui.components.edgeScroll
import com.nexusstream.app.ui.components.reorderRows
import com.nexusstream.app.ui.youtube.timeLeftText
import com.nexusstream.app.model.MediaItemModel
import org.junit.Assert.assertEquals
import org.junit.Test

class ListGesturesTest {
    private fun item(id: String) = MediaItemModel(id = id, title = id, artistOrChannel = "", audioUrl = "", videoUrl = "", artworkUrl = "", durationMs = 0L)

    @Test fun rowsOfRepeatedVideosGetTheirOwnKeys() =
        assertEquals(listOf("a#1", "b#1", "a#2"), reorderRows(listOf(item("a"), item("b"), item("a"))).map { it.key })

    @Test fun theOtherCopyKeepsItsKeyWhenOneIsRemoved() {
        val rows = reorderRows(listOf(item("a"), item("b"), item("a")))
        val left = reorderRows(listOf(item("b"), item("a")), rows.drop(1))
        assertEquals(listOf("b#1", "a#2"), left.map { it.key })
        assertEquals(3, reorderRows(listOf(item("a"), item("b"), item("a")), left).map { it.key }.toSet().size)
    }

    @Test fun listScrollsOnlyWhenTheRowReachesPastAnEdge() {
        assertEquals(0f, edgeScroll(100f, 200f, 0f, 1000f, 10f), 0f)
        assertEquals(-5f, edgeScroll(-50f, 50f, 0f, 1000f, 10f), 0f)
        assertEquals(10f, edgeScroll(1200f, 1300f, 0f, 1000f, 10f), 0f)
    }

    @Test fun timeLeftReadsNaturally() {
        assertEquals("12 min left", timeLeftText(24 * 60_000L, 0.5f))
        assertEquals("Less than a minute left", timeLeftText(60_000L, 0.8f))
        assertEquals("1 hr 30 min left", timeLeftText(180 * 60_000L, 0.5f))
        assertEquals("2 hr left", timeLeftText(120 * 60_000L, 0f))
        assertEquals("", timeLeftText(0L, 0.5f))
    }
}
