package com.nexusstream.app.media

import com.nexusstream.app.model.MediaItemModel
import com.nexusstream.app.model.PlaybackMode
import com.nexusstream.app.model.StreamRepeatMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackResilienceTest {
    private fun item(id: String, videoId: String = "", source: String = "https://www.youtube.com/watch?v=$id") = MediaItemModel(
        id = id, title = id, artistOrChannel = "", audioUrl = "", videoUrl = "", artworkUrl = "", durationMs = 1000L,
        videoId = videoId, sourceUrl = source
    )

    // ---- a stream that silently stops ----

    @Test
    fun aWaitWithoutAnyDataIsAStallOnce() {
        val watch = StallWatch(limitMs = 1_000)
        assertFalse(watch.stalled(true, 5, 10, nowMs = 0))
        assertFalse(watch.stalled(true, 5, 10, nowMs = 999))
        assertTrue(watch.stalled(true, 5, 10, nowMs = 1_000))
        assertFalse("reported once, then the wait starts over", watch.stalled(true, 5, 10, nowMs = 1_400))
        assertTrue(watch.stalled(true, 5, 10, nowMs = 2_400))
    }

    @Test
    fun aSlowConnectionThatStillDeliversIsNotAStall() {
        val watch = StallWatch(limitMs = 1_000)
        for (t in 0L..5_000L step 500) assertFalse(watch.stalled(true, 5, bufferedMs = 10 + t, nowMs = t))
    }

    @Test
    fun playingOrPausingInBetweenStartsTheWaitOver() {
        val watch = StallWatch(limitMs = 1_000)
        watch.stalled(true, 5, 10, nowMs = 0)
        assertFalse(watch.stalled(false, 5, 10, nowMs = 900))
        assertFalse(watch.stalled(true, 5, 10, nowMs = 1_100))
        assertFalse(watch.stalled(true, 5, 10, nowMs = 2_000))
        assertTrue(watch.stalled(true, 5, 10, nowMs = 2_100))
    }

    // ---- what plays next ----

    private val queue = listOf(item("a"), item("b"))

    @Test
    fun theNextItemFollowsTheQueueAndTheRepeatMode() {
        assertEquals("b", upcomingItem(PlaybackState(queue = queue), emptyList(), music = true)?.id)
        val last = PlaybackState(queue = queue, queueIndex = 1)
        assertNull(upcomingItem(last, emptyList(), music = true))
        assertEquals("a", upcomingItem(last.copy(repeatMode = StreamRepeatMode.ALL), emptyList(), music = true)?.id)
        assertNull(upcomingItem(PlaybackState(queue = queue, repeatMode = StreamRepeatMode.ONE), emptyList(), music = true))
        assertNull(upcomingItem(PlaybackState(queue = queue, sleepAfterTrack = true), emptyList(), music = true))
    }

    @Test
    fun aVideoContinuesWithTheFirstNewRelatedOneWhenAutoplayIsOn() {
        val last = PlaybackState(queue = listOf(item("a")), autoplayNext = true)
        val related = listOf(item("a"), item("r"))
        assertEquals("r", upcomingItem(last, related, music = false)?.id)
        assertNull(upcomingItem(last.copy(autoplayNext = false), related, music = false))
    }

    @Test
    fun aSongInVideoModeUsesItsMusicVideo() {
        val song = item("song", videoId = "clip")
        assertEquals("https://www.youtube.com/watch?v=clip", streamSourceOf(song, PlaybackMode.VIDEO))
        assertEquals(song.sourceUrl, streamSourceOf(song, PlaybackMode.AUDIO_ONLY))
        assertEquals("a download has no page", "", streamSourceOf(item("d", videoId = "clip", source = ""), PlaybackMode.VIDEO))
    }

    // ---- deleted downloads ----

    @Test
    fun aDeletedDownloadIsStreamedAgain() {
        val file = "file:///data/user/0/app/files/downloads/dQw4w9WgXcQ.mp4"
        val local = item("dQw4w9WgXcQ", source = "").copy(audioUrl = file, videoUrl = file)
        assertEquals(local, streamedIfFileIsGone(local) { true })
        val streamed = streamedIfFileIsGone(local) { path ->
            assertEquals("/data/user/0/app/files/downloads/dQw4w9WgXcQ.mp4", path)
            false
        }
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", streamed.sourceUrl)
        assertEquals("", streamed.audioUrl)
        val online = item("dQw4w9WgXcQ")
        assertEquals(online, streamedIfFileIsGone(online) { false })
    }
}
