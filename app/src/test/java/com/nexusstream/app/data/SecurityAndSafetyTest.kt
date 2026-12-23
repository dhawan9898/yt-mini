package com.nexusstream.app.data

import com.nexusstream.app.DeepLinks
import com.nexusstream.app.media.AutoLibrary
import com.nexusstream.app.model.MediaItemModel
import com.nexusstream.app.notifications.SmartDownloadsWorker
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

/** The Google session stays with Google, links and files from outside are checked, and no change is lost. */
class SecurityAndSafetyTest {
    private lateinit var server: MockWebServer
    private lateinit var folder: File

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        folder = Files.createTempDirectory("safety").toFile()
        LibraryRepository.resetForTest()
    }

    @After
    fun tearDown() {
        server.shutdown()
        folder.deleteRecursively()
        LibraryRepository.resetForTest()
    }

    private fun item(id: String) = MediaItemModel(
        id = id, title = "Title $id", artistOrChannel = "Channel",
        audioUrl = "", videoUrl = "", artworkUrl = "", durationMs = 1000L
    )

    // ---- the Google session ----

    @Test
    fun theSessionGoesOnlyToTheSiteItWasMeantFor() {
        val youtube = "https://www.youtube.com/youtubei/v1/browse".toHttpUrl()
        assertTrue(SessionGuard.mayCarrySession(youtube, youtube))
        assertTrue(SessionGuard.mayCarrySession("https://music.youtube.com/".toHttpUrl(), youtube))
        assertFalse("plain HTTP", SessionGuard.mayCarrySession("http://www.youtube.com/".toHttpUrl(), youtube))
        assertFalse("another site", SessionGuard.mayCarrySession("https://example.com/".toHttpUrl(), youtube))
        assertFalse("a lookalike", SessionGuard.mayCarrySession("https://evilyoutube.com/".toHttpUrl(), youtube))
        assertFalse("a lookalike", SessionGuard.mayCarrySession("https://youtube.com.example.com/".toHttpUrl(), youtube))
        assertFalse("from another site", SessionGuard.mayCarrySession(youtube, "https://example.com/".toHttpUrl()))
    }

    @Test
    fun sessionHeadersAreRemovedBeforeTheyReachAnotherServer() {
        server.enqueue(MockResponse().setBody("ok"))
        val request = Request.Builder().url(server.url("/"))
            .header("Cookie", "SID=secret").header("Authorization", "SAPISIDHASH secret").header("Accept", "text/plain").build()
        OkHttpClient.Builder().addNetworkInterceptor(SessionGuard).build().newCall(request).execute().close()

        val received = server.takeRequest()
        assertNull(received.getHeader("Cookie"))
        assertNull(received.getHeader("Authorization"))
        assertEquals("text/plain", received.getHeader("Accept"))
    }

    // ---- what comes from outside ----

    @Test
    fun onlyRealVideoIdsAndWebLinksAreAccepted() {
        assertTrue(DeepLinks.isVideoId("dQw4w9WgXcQ"))
        assertFalse(DeepLinks.isVideoId("dQw4w9WgXcQ&list=x"))
        assertFalse(DeepLinks.isVideoId("../../etc/x"))
        assertFalse(DeepLinks.isVideoId(""))

        assertEquals("https://example.com/a", WatchExtras.webLink("https://example.com/a"))
        assertNull(WatchExtras.webLink("intent://x#Intent;scheme=y;end"))
        assertNull(WatchExtras.webLink("file:///data/data/x"))
        assertNull(WatchExtras.webLink(""))
    }

    @Test
    fun mediaBrowserPagesNeverOverflow() {
        assertEquals(0 to 2, AutoLibrary.pageRange(5, 0, 2))
        assertEquals(4 to 5, AutoLibrary.pageRange(5, 2, 2))
        assertEquals(5 to 5, AutoLibrary.pageRange(5, 9, 2))
        assertEquals(0 to 5, AutoLibrary.pageRange(5, 0, Int.MAX_VALUE))
        assertEquals(5 to 5, AutoLibrary.pageRange(5, Int.MAX_VALUE, Int.MAX_VALUE))
        assertEquals(0 to 0, AutoLibrary.pageRange(5, -1, -1))
    }

    // ---- downloads ----

    private fun pending(id: String, label: String = "720p video") = PendingDownload(item(id), label, "mp4", isVideo = true)

    @Test
    fun aDownloadsFileNameStaysInItsFolder() {
        assertEquals("dQw4w9WgXcQ", DownloadRepository.fileName(pending("dQw4w9WgXcQ")))
        assertFalse(DownloadRepository.fileName(pending("../../shared_prefs/x")).contains("/"))
        assertFalse(DownloadRepository.fileName(pending("..")).contains("."))
    }

    private fun download(part: File, path: String) =
        runBlocking { DownloadRepository.transfer(part, server.url(path).toString()) { _, _ -> } }

    @Test
    fun aDownloadResumesWhereItStopped() {
        val part = File(folder, "a.part").apply { writeText("hello ") }
        server.enqueue(MockResponse().setResponseCode(206).setHeader("Content-Range", "bytes 6-10/11").setBody("world"))
        assertEquals(11L, download(part, "/v?clen=11"))
        assertEquals("hello world", part.readText())
        assertTrue(server.takeRequest().getHeader("Range")!!.startsWith("bytes=6-"))
    }

    @Test
    fun aDownloadCutShortIsNeverReportedAsComplete() {
        val part = File(folder, "b.part").apply { writeText("hello ") }
        server.enqueue(MockResponse().setResponseCode(206).setHeader("Content-Range", "bytes 6-10/11").setBody(""))
        try {
            download(part, "/v?clen=11")
            fail("an incomplete file was accepted")
        } catch (expected: IOException) {
            assertEquals("what is there is kept for resuming", "hello ", part.readText())
        }
    }

    @Test
    fun aPartialFileLargerThanTheVideoStartsAgain() {
        val part = File(folder, "c.part").apply { writeText("the bytes of some other file") }
        server.enqueue(MockResponse().setResponseCode(206).setHeader("Content-Range", "bytes 0-4/5").setBody("fresh"))
        assertEquals(5L, download(part, "/v?clen=5"))
        assertArrayEquals("fresh".toByteArray(), part.readBytes())
    }

    @Test
    fun smartDownloadsNeverClaimTheUsersOwnDownloads() {
        val own = SmartDownloadsWorker.ownPicks(
            picks = setOf("new", "earlierPick", "usersOwn"), before = setOf("earlierPick"), onDevice = setOf("earlierPick", "usersOwn")
        )
        assertEquals(setOf("new", "earlierPick"), own)
    }

    // ---- the library ----

    @Test
    fun undoingOneChangeKeepsTheOthers() {
        val before = listOf(item("a"), item("b"), item("c"))
        // "b" was removed, then "d" added; only the removal failed.
        val now = listOf(item("d"), item("a"), item("c"))
        assertEquals(listOf("d", "b", "a", "c"), LibraryRepository.restoreItem(now, before, "b").map { it.id })
        // "d" was added and that failed.
        assertEquals(listOf("a", "c"), LibraryRepository.restoreItem(now, before, "d").map { it.id })
        assertEquals(listOf("c"), LibraryRepository.restoreItem(emptyList(), before, "c").map { it.id })
    }

    @Test
    fun channelsFromTheAccountStartWithNothingNew() {
        val start = System.currentTimeMillis()
        LibraryRepository.syncGoogleSubscriptions(listOf(LibraryRepository.ChannelSub("A", "", "url")))
        assertTrue(LibraryRepository.subscriptions.value.single().lastSeenMs >= start)

        LibraryRepository.syncGoogleSubscriptions(listOf(LibraryRepository.ChannelSub("A", "", "url", lastSeenMs = 5L)))
        assertTrue("what was seen here is kept", LibraryRepository.subscriptions.value.single().lastSeenMs >= start)
    }

    @Test
    fun backupsKeepClips() {
        LibraryRepository.addClip(item("v"), 1_000L, 5_000L, "Best part")
        LibraryRepository.createPlaylist("Mix")
        val backup = LibraryRepository.exportBackup()

        LibraryRepository.resetForTest()
        assertTrue(LibraryRepository.importBackup(backup))
        assertEquals("Best part", LibraryRepository.clips.value.single().title)
        assertEquals("Mix", LibraryRepository.playlists.value.single().name)

        // A backup from before clips were included leaves the clips alone.
        val old = org.json.JSONObject(backup).apply { remove("clips") }.toString()
        assertTrue(LibraryRepository.importBackup(old))
        assertEquals(1, LibraryRepository.clips.value.size)
    }
}
