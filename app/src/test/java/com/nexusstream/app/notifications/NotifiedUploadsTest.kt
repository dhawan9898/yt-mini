package com.nexusstream.app.notifications

import com.nexusstream.app.data.LibraryRepository.ChannelSub
import com.nexusstream.app.data.NotifyLevel
import com.nexusstream.app.model.MediaItemModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotifiedUploadsTest {

    private val hour = 60 * 60_000L
    private val now = 100_000_000_000L

    private fun video(id: String, publishedAt: Long) = MediaItemModel(
        id = id, title = id, artistOrChannel = "A",
        audioUrl = "", videoUrl = "", artworkUrl = "", durationMs = 0L, publishedAtMs = publishedAt
    )

    private fun sub(level: NotifyLevel = NotifyLevel.ALL) = ChannelSub("A", "", "", 0L, level, 0L)

    @Test
    fun aVideoWhosePublishTimeMovesIsNotifiedOnce() {
        val first = UploadNotifications.select(listOf(sub()), listOf(video("v1", now - 2 * hour)), now)
        val state = NotifiedUploads().record(first, now)
        // Half an hour later the same "2 hours ago" reads as a newer time.
        val later = now + hour / 2
        assertTrue(UploadNotifications.select(listOf(sub()), listOf(video("v1", later - 2 * hour)), later, state).isEmpty())
    }

    @Test
    fun thePersonalizedGapCountsFromTheLastNotification() {
        val state = NotifiedUploads(times = mapOf("A" to now - hour))
        val feed = listOf(video("v2", now - 1))
        assertTrue(UploadNotifications.select(listOf(sub(NotifyLevel.PERSONALIZED)), feed, now, state).isEmpty())
        val later = now + 12 * hour
        assertEquals(1, UploadNotifications.select(listOf(sub(NotifyLevel.PERSONALIZED)), feed, later, state).size)
    }

    @Test
    fun newVideosThatWereNotShownAreRememberedToo() {
        val feed = (1..5).map { video("v$it", it * 1000L) }
        val state = NotifiedUploads().record(UploadNotifications.select(listOf(sub()), feed, now), now)
        assertEquals(setOf("v1", "v2", "v3", "v4", "v5"), state.ids.toSet())
    }

    @Test
    fun whatWasNotifiedSurvivesSaving() {
        val state = NotifiedUploads(listOf("a", "b"), mapOf("A" to 5L))
        assertEquals(state, NotifiedUploads.fromJson(state.toJson()))
        assertEquals(NotifiedUploads(), NotifiedUploads.fromJson(null))
        assertEquals(NotifiedUploads(), NotifiedUploads.fromJson("not json"))
    }

    @Test
    fun offlinePicksAreOnlyReplacedForTheRightAccount() {
        assertTrue(SmartDownloadsWorker.canReplacePicks(signedIn = true, accountSaved = true))
        assertTrue(SmartDownloadsWorker.canReplacePicks(signedIn = false, accountSaved = false))
        assertFalse(SmartDownloadsWorker.canReplacePicks(signedIn = false, accountSaved = true))
    }
}
