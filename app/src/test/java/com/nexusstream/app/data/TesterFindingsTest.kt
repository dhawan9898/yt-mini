package com.nexusstream.app.data

import com.nexusstream.app.model.MediaItemModel
import com.nexusstream.app.ui.components.FriendlyError
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** Problems found while testing 3.2.0. */
class TesterFindingsTest {
    private fun item(id: String) = MediaItemModel(
        id = id, title = id, artistOrChannel = "", audioUrl = "", videoUrl = "", artworkUrl = "", durationMs = 1000L
    )

    // ---- an expired session must not empty the library ----

    @Test
    fun anErrorAnswerIsNotAnEmptyPlaylist() {
        val expired = JSONObject(
            """{"responseContext":{},"alerts":[{"alertRenderer":{"type":"ERROR","text":{"runs":[{"text":"The playlist does not exist."}]}}}]}"""
        )
        val error = runCatching { AccountApi.checkPlaylistAnswer(expired, firstPage = true) }.exceptionOrNull()
        assertEquals("The playlist does not exist.", error?.message)
        assertTrue(runCatching { AccountApi.checkPlaylistAnswer(JSONObject("{}"), firstPage = true) }.isFailure)
    }

    @Test
    fun aRealAnswerIsAcceptedAlsoWhenThePlaylistIsEmpty() {
        AccountApi.checkPlaylistAnswer(JSONObject("""{"contents":{"twoColumnBrowseResultsRenderer":{}}}"""), firstPage = true)
        // "Unavailable videos are hidden" is only a remark.
        AccountApi.checkPlaylistAnswer(
            JSONObject("""{"contents":{},"alerts":[{"alertWithButtonRenderer":{"type":"INFO","text":{"simpleText":"Hidden"}}}]}"""), firstPage = true
        )
        AccountApi.checkPlaylistAnswer(JSONObject("""{"onResponseReceivedActions":[]}"""), firstPage = false)
    }

    // ---- history ----

    @Test
    fun videosWatchedOfflineKeepTheirPlaceInTheHistory() {
        val local = listOf("c", "offline", "b", "gone", "a").map(::item)
        val account = listOf("d", "c", "b", "a").map(::item)
        val merged = LibraryRepository.mergeHistory(local, account, keep = setOf("offline")).map { it.id }
        assertEquals(listOf("d", "c", "offline", "b", "a"), merged)
    }

    @Test
    fun offlineVideosOlderOrNewerThanEverythingElseStayAtTheEnds() {
        val account = listOf("b", "a").map(::item)
        assertEquals(
            listOf("n2", "n1", "b", "a", "old"),
            LibraryRepository.mergeHistory(listOf("n2", "n1", "b", "a", "old").map(::item), account, setOf("n1", "n2", "old")).map { it.id }
        )
        assertEquals(listOf("x", "y"), LibraryRepository.mergeHistory(listOf("x", "y").map(::item), emptyList(), setOf("x", "y")).map { it.id })
    }

    // ---- subscriptions offline ----

    @Test
    fun aFeedWhereEverythingFailedIsAFailureNotAnEmptyFeed() {
        val offline = Result.failure<Int>(IOException("offline"))
        assertTrue(runCatching { YouTubeRepository.someOf(listOf(offline, offline)) }.exceptionOrNull() is IOException)
        assertEquals(listOf(1), YouTubeRepository.someOf(listOf(offline, Result.success(1))))
        assertEquals(emptyList<Int>(), YouTubeRepository.someOf(emptyList<Result<Int>>()))
    }

    // ---- downloads ----

    @Test
    fun aDownloadSaysWhatItIsWaitingFor() {
        assertNull(DownloadRepository.waitingFor(online = true, metered = true, wifiOnly = false))
        assertNull(DownloadRepository.waitingFor(online = true, metered = false, wifiOnly = true))
        assertEquals("Wi-Fi", DownloadRepository.waitingFor(online = true, metered = true, wifiOnly = true))
        assertEquals("Wi-Fi", DownloadRepository.waitingFor(online = false, metered = false, wifiOnly = true))
        assertEquals("a connection", DownloadRepository.waitingFor(online = false, metered = false, wifiOnly = false))
    }

    @Test
    fun aFullPhoneIsNotReportedAsOffline() {
        assertEquals(FriendlyError.STORAGE_FULL, FriendlyError.message(IOException("write failed: ENOSPC (No space left on device)")))
        assertEquals(FriendlyError.STORAGE_FULL, FriendlyError.message(IllegalStateException("x", IOException("No space left on device"))))
        assertEquals(FriendlyError.OFFLINE, FriendlyError.message(IOException("reset")))
    }
}
