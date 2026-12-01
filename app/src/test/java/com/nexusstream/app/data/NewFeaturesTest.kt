package com.nexusstream.app.data

import com.nexusstream.app.model.MediaContentType
import com.nexusstream.app.model.MediaItemModel
import com.nexusstream.app.ui.youtube.CLIP_MAX_MS
import com.nexusstream.app.ui.youtube.CLIP_MIN_MS
import com.nexusstream.app.ui.youtube.clipRange
import com.nexusstream.app.ui.youtube.clipShareUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Quiet hours, clips and Speed dial. */
class NewFeaturesTest {

    @Before
    fun reset() = LibraryRepository.resetForTest()

    private fun item(id: String, music: Boolean = false) = MediaItemModel(
        id = id, title = "Title $id", artistOrChannel = "Channel",
        audioUrl = "", videoUrl = "", artworkUrl = "", durationMs = 200_000L,
        contentType = if (music) MediaContentType.MUSIC_TRACK else MediaContentType.YOUTUBE_VIDEO
    )

    // ---- quiet hours ----

    @Test
    fun quietHoursOffWhenStartIsNegativeOrEmpty() {
        assertFalse(AppSettings.isQuietAt(23 * 60, start = -1, end = 7 * 60))
        assertFalse(AppSettings.isQuietAt(5 * 60, start = 5 * 60, end = 5 * 60))
    }

    @Test
    fun quietHoursAcrossMidnight() {
        val start = 22 * 60
        val end = 7 * 60
        assertTrue(AppSettings.isQuietAt(23 * 60, start, end))
        assertTrue(AppSettings.isQuietAt(0, start, end))
        assertTrue(AppSettings.isQuietAt(6 * 60 + 59, start, end))
        assertFalse(AppSettings.isQuietAt(7 * 60, start, end))
        assertFalse(AppSettings.isQuietAt(12 * 60, start, end))
        assertFalse(AppSettings.isQuietAt(21 * 60 + 59, start, end))
    }

    @Test
    fun quietHoursWithinOneDay() {
        assertTrue(AppSettings.isQuietAt(1 * 60, start = 0, end = 6 * 60))
        assertFalse(AppSettings.isQuietAt(6 * 60, start = 0, end = 6 * 60))
        assertFalse(AppSettings.isQuietAt(23 * 60, start = 0, end = 6 * 60))
    }

    // ---- clips ----

    @Test
    fun clipRangeClampsLength() {
        val short = clipRange(10_000L, 1_000L, 0L)
        assertEquals(CLIP_MIN_MS, short.last - short.first)
        val long = clipRange(10_000L, 600_000L, 0L)
        assertEquals(CLIP_MAX_MS, long.last - long.first)
    }

    @Test
    fun clipNearTheEndSlidesBackToFit() {
        val range = clipRange(positionMs = 95_000L, lengthMs = 15_000L, durationMs = 100_000L)
        assertEquals(85_000L, range.first)
        assertEquals(100_000L, range.last)
    }

    @Test
    fun clipOfAVeryShortVideoIsTheWholeVideo() {
        val range = clipRange(positionMs = 2_000L, lengthMs = 30_000L, durationMs = 4_000L)
        assertEquals(0L, range.first)
        assertEquals(4_000L, range.last)
    }

    @Test
    fun clipShareUrlStartsAtTheClipInSeconds() {
        assertEquals("https://youtu.be/abcdefghijk?t=83", clipShareUrl("abcdefghijk", 83_900L))
    }

    @Test
    fun clipsAreNewestFirstAndSurviveJson() {
        LibraryRepository.addClip(item("v1"), 1_000L, 16_000L, "First")
        LibraryRepository.addClip(item("v2"), 5_000L, 2_000L, "  ")
        val clips = LibraryRepository.clips.value
        assertEquals(listOf("v2", "v1"), clips.map { it.item.id })
        // A blank title uses the video's; an end before the start becomes at least a second long.
        assertEquals("Title v2", clips[0].title)
        assertEquals(6_000L, clips[0].endMs)

        val restored = LibraryRepository.clipsFromJson(LibraryRepository.clipsToJson(clips))
        assertEquals(clips.map { Triple(it.item.id, it.startMs, it.endMs) }, restored.map { Triple(it.item.id, it.startMs, it.endMs) })
        assertEquals(clips.map { it.title }, restored.map { it.title })
    }

    @Test
    fun removeClip() {
        val clip = LibraryRepository.addClip(item("v1"), 0L, 10_000L, "x")
        LibraryRepository.removeClip(clip.id)
        assertTrue(LibraryRepository.clips.value.isEmpty())
    }

    @Test
    fun brokenClipJsonGivesNoClips() {
        assertTrue(LibraryRepository.clipsFromJson("not json").isEmpty())
        assertTrue(LibraryRepository.clipsFromJson(null).isEmpty())
    }

    // ---- Speed dial ----

    @Test
    fun speedDialShowsPinsThenRecentSongsWithoutRepeats() {
        val pins = listOf(item("p1", music = true), item("p2", music = true))
        val played = listOf(
            item("s1", music = true), item("p1", music = true), item("video"), item("s1", music = true), item("s2", music = true)
        )
        val shown = LibraryRepository.speedDialItems(pins, played).map { it.id }
        assertEquals(listOf("p1", "p2", "s1", "s2"), shown)
    }

    @Test
    fun speedDialHoldsAtMostNine() {
        val played = (1..20).map { item("s$it", music = true) }
        assertEquals(LibraryRepository.SPEED_DIAL_SIZE, LibraryRepository.speedDialItems(emptyList(), played).size)
    }

    @Test
    fun togglePinAddsAndRemoves() {
        LibraryRepository.togglePin(item("a", music = true))
        assertTrue(LibraryRepository.isPinned("a"))
        LibraryRepository.togglePin(item("a", music = true))
        assertFalse(LibraryRepository.isPinned("a"))
    }

    @Test
    fun pinningPastNineDropsTheOldestPin() {
        (1..10).forEach { LibraryRepository.togglePin(item("p$it", music = true)) }
        val pins = LibraryRepository.speedDial.value.map { it.id }
        assertEquals(9, pins.size)
        assertFalse("p1" in pins)
        assertTrue("p10" in pins)
    }
}
