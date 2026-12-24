package com.nexusstream.app.data

import com.nexusstream.app.model.MediaItemModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

class DownloadQueueTest {

    private val item = MediaItemModel(
        id = "abcdefghijk", title = "T", artistOrChannel = "C",
        audioUrl = "", videoUrl = "", artworkUrl = "", durationMs = 0L
    )
    private val pending = PendingDownload(item, "128 kbps", "m4a", isVideo = false)

    @Test
    fun aDroppedConnectionIsTriedAgainAFewTimes() {
        assertTrue(DownloadRepository.shouldRetry(IOException("reset"), 0))
        assertTrue(DownloadRepository.shouldRetry(IllegalStateException("HTTP 403"), 1))
        assertTrue(DownloadRepository.shouldRetry(IllegalStateException("HTTP 503"), 2))
        assertFalse(DownloadRepository.shouldRetry(IOException("reset"), 3))
        assertFalse(DownloadRepository.shouldRetry(IllegalStateException("HTTP 404"), 0))
        assertFalse(DownloadRepository.shouldRetry(IllegalStateException("Couldn't save the downloaded file"), 0))
    }

    @Test
    fun aChangedWifiRuleLeavesPausedAndFailedDownloadsAlone() {
        assertTrue(DownloadRepository.shouldRequeue(pending, DownloadState.Downloading(0.5f)))
        // Shown as paused after a restart, but the user never paused it.
        assertTrue(DownloadRepository.shouldRequeue(pending, DownloadState.Paused(0.5f)))
        assertFalse(DownloadRepository.shouldRequeue(pending.copy(userPaused = true), DownloadState.Paused(0.5f)))
        assertFalse(DownloadRepository.shouldRequeue(pending, DownloadState.Error("x")))
    }

    @Test
    fun downloadAllSaysWhatHappened() {
        assertEquals("Nothing to download", DownloadRepository.bulkMessage(BulkResult(0, 0, 0)))
        assertEquals("Already downloaded", DownloadRepository.bulkMessage(BulkResult(3, 0, 0)))
        assertEquals("Downloading 1 song", DownloadRepository.bulkMessage(BulkResult(3, 1, 0)))
        assertEquals("Downloading 2 songs. 1 song couldn't be started.", DownloadRepository.bulkMessage(BulkResult(3, 2, 1)))
        assertTrue(DownloadRepository.bulkMessage(BulkResult(3, 0, 3)).startsWith("Couldn't start"))
    }

    @Test
    fun safeModeMovesTheCacheAsideBeforeDeletingIt() {
        val cache = File.createTempFile("cache", "").apply { delete(); mkdirs() }
        try {
            assertNull(CrashReporter.moveAside(cache))
            File(cache, "images").apply { mkdirs() }.resolve("a").writeText("x")
            File(cache, "snapshot").writeText("y")
            val trash = CrashReporter.moveAside(cache)!!
            assertEquals(listOf(trash.name), cache.list()!!.toList())
            assertEquals("x", File(trash, "images/a").readText())
        } finally {
            cache.deleteRecursively()
        }
    }

    @Test
    fun cancellingAnUploadStepCancelsItsCall() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
            server.start()
            val call = OkHttpClient().newCall(Request.Builder().url(server.url("/upload")).build())
            runBlocking {
                val job = launch(Dispatchers.IO) { with(VideoUpload) { call.await { } } }
                assertTrue(server.takeRequest(5, TimeUnit.SECONDS) != null)
                job.cancelAndJoin()
            }
            assertTrue(call.isCanceled())
        }
    }
}
