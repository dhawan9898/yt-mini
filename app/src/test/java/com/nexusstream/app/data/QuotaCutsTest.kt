package com.nexusstream.app.data

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The December quota items (Q1, Q2, Q3, Q6, Q7, Q8, Q9): units are never bought twice or for nothing. */
class QuotaCutsTest {
    private lateinit var server: MockWebServer
    private lateinit var quota: QuotaTracker
    private lateinit var folder: File

    private val chart = """{"items":[{"id":"abcdefghijk","snippet":{"title":"T","channelId":"UC1","channelTitle":"C"},"contentDetails":{"duration":"PT5M"}}]}"""

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        quota = QuotaTracker(MemoryQuotaStore(), dailyLimit = 1_000)
        folder = Files.createTempDirectory("yapi").toFile()
        DiskCache.initForTest(folder)
    }

    @After
    fun tearDown() {
        server.shutdown()
        YouTubeDataApi.configure("")
        folder.deleteRecursively()
    }

    private fun configure(persistent: Boolean = false) =
        YouTubeDataApi.configureForTest("TEST_KEY", server.url("/youtube/v3/").toString(), quota, persistent = persistent)

    @Test
    fun answersSurviveARestartWhenPersistent() {
        configure(persistent = true)
        server.enqueue(MockResponse().setBody(chart))
        assertEquals(1, YouTubeDataApi.trending("US").items.size)

        YouTubeDataApi.clearMemoryForTest() // as after Android killed the app
        assertEquals("served from disk", 1, YouTubeDataApi.trending("US").items.size)
        assertEquals(1, server.requestCount)
        assertEquals(1, quota.used())
    }

    @Test
    fun withoutPersistenceARestartAsksAgain() {
        configure(persistent = false)
        server.enqueue(MockResponse().setBody(chart))
        server.enqueue(MockResponse().setBody(chart))
        YouTubeDataApi.trending("US")
        YouTubeDataApi.clearMemoryForTest()
        YouTubeDataApi.trending("US")
        assertEquals(2, server.requestCount)
    }

    @Test
    fun diskKeysAreShortAndSafe() {
        val key = YouTubeDataApi.diskKey("videos?id=" + (1..50).joinToString(",") { "x".repeat(11) })
        assertTrue(key.length < 64)
        assertTrue(key.matches(Regex("[a-z0-9_]+")))
    }

    @Test
    fun twoCallersAtOnceShareOneRequest() {
        configure()
        server.enqueue(MockResponse().setBody(chart).setBodyDelay(400, TimeUnit.MILLISECONDS))
        val start = CountDownLatch(1)
        val results = java.util.concurrent.ConcurrentLinkedQueue<Int>()
        val threads = (1..2).map {
            Thread {
                start.await()
                results += runCatching { YouTubeDataApi.trending("US").items.size }.getOrDefault(-1)
            }.also { it.start() }
        }
        start.countDown()
        threads.forEach { it.join(5_000) }
        assertEquals(listOf(1, 1), results.toList())
        assertEquals("one request", 1, server.requestCount)
        assertEquals("one unit", 1, quota.used())
    }

    @Test
    fun unitsComeBackWhenNothingReachedGoogle() {
        configure()
        repeat(3) { server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START)) }
        try {
            YouTubeDataApi.trending("US")
            fail("expected a network error")
        } catch (e: YouTubeApiException) {
            assertEquals("network", e.reason)
        }
        assertEquals(0, quota.used())
        assertTrue(quota.usedByFeature().isEmpty())
    }

    @Test
    fun anErrorFromGoogleIsNotBoughtAgainForAWhile() {
        configure()
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":{"errors":[{"reason":"playlistNotFound"}],"message":"not found"}}"""))
        repeat(2) {
            try {
                YouTubeDataApi.playlistVideos("PLmissing")
                fail("expected an error")
            } catch (e: YouTubeApiException) {
                assertEquals("playlistNotFound", e.reason)
            }
        }
        assertEquals("asked once", 1, server.requestCount)
        assertEquals(1, quota.used())
    }

    @Test
    fun extrasStopBeforeTheReserveButPagesYouOpenDoNot() {
        val q = QuotaTracker(MemoryQuotaStore(), dailyLimit = 100, expensiveLimit = 100, reserve = 10)
        assertTrue(q.tryCharge(90, "HOME", essential = false))
        assertFalse("charts and pictures stop at the reserve", q.canAfford(1, essential = false))
        assertTrue("the watch page may use it", q.tryCharge(1, "VIDEO", essential = true))
    }

    @Test
    fun unitsAreCountedByFeature() {
        configure()
        server.enqueue(MockResponse().setBody(chart))
        server.enqueue(MockResponse().setBody("""{"items":[]}"""))
        YouTubeDataApi.trending("US")
        YouTubeDataApi.channels(listOf("UC1"), YouTubeDataApi.Feature.PICTURES)
        assertEquals(mapOf("HOME" to 1, "PICTURES" to 1), quota.usedByFeature())
        assertEquals(listOf(YouTubeDataApi.Feature.HOME, YouTubeDataApi.Feature.PICTURES).toSet(), YouTubeDataApi.quotaByFeature.map { it.first }.toSet())
    }

    @Test
    fun featureCountsStartAgainEachDay() {
        var now = 1_700_000_000_000L
        val store = MemoryQuotaStore()
        val q = QuotaTracker(store, now = { now })
        q.tryCharge(5, "SEARCH")
        assertEquals(mapOf("SEARCH" to 5), q.usedByFeature())
        now += 24 * 60 * 60_000L
        assertTrue(q.usedByFeature().isEmpty())
    }

    @Test
    fun asksForOnlyTheFieldsItReads() {
        configure()
        server.enqueue(MockResponse().setBody(chart))
        YouTubeDataApi.trending("US")
        val fields = server.takeRequest().requestUrl!!.queryParameter("fields").orEmpty()
        assertTrue(fields.startsWith("nextPageToken,items(id,snippet("))
    }

    @Test
    fun aRejectedFieldsSelectionFallsBackToTheWholeAnswer() {
        configure()
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":{"errors":[{"reason":"invalidParameter"}],"message":"Invalid field selection"}}"""))
        server.enqueue(MockResponse().setBody(chart))
        assertEquals(1, YouTubeDataApi.trending("US").items.size)
        server.takeRequest()
        assertNull("asked again without fields", server.takeRequest().requestUrl!!.queryParameter("fields"))
    }

    @Test
    fun sendsTheHeadersARestrictedKeyNeeds() {
        YouTubeDataApi.configureForTest("TEST_KEY", server.url("/youtube/v3/").toString(), quota, packageName = "com.nexusstream.app", certSha1 = "c9:8d:6c:67")
        server.enqueue(MockResponse().setBody(chart))
        YouTubeDataApi.trending("US")
        val request = server.takeRequest()
        assertEquals("com.nexusstream.app", request.getHeader("X-Android-Package"))
        assertEquals("C98D6C67", request.getHeader("X-Android-Cert"))
    }

    @Test
    fun shortsFeedIsTheChannelsUushPlaylist() {
        assertEquals(
            "https://www.youtube.com/feeds/videos.xml?playlist_id=UUSHabcdefghijklmnopqrstuv",
            FeedParsing.shortsFeedUrl("UCabcdefghijklmnopqrstuv")
        )
    }
}
