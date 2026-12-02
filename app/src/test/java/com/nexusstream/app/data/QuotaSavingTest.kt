package com.nexusstream.app.data

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

/** The changes that keep the app off the Data API quota where the website can answer instead. */
class QuotaSavingTest {
    private lateinit var server: MockWebServer
    private lateinit var quota: QuotaTracker

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        quota = QuotaTracker(MemoryQuotaStore(), dailyLimit = 1_000)
        YouTubeDataApi.configureForTest("TEST_KEY", server.url("/youtube/v3/").toString(), quota)
    }

    @After
    fun tearDown() {
        server.shutdown()
        YouTubeDataApi.configure("")
        Locale.setDefault(Locale.US)
    }

    private fun channelsJson(ids: List<String>) = """{"items":[${ids.joinToString(",") { id ->
        """{"id":"$id","snippet":{"title":"T","thumbnails":{"high":{"url":"https://img/$id.jpg"}}},"statistics":{}}"""
    }}]}"""

    @Test
    fun manyChannelPicturesCostOneUnitTogether() {
        val ids = (10..39).map { "UC" + "a".repeat(20) + it }   // 30 distinct UC ids, 24 chars each
        val urls = ids.map { "https://www.youtube.com/channel/$it" } + "https://www.youtube.com/@handle"
        server.enqueue(MockResponse().setResponseCode(200).setBody(channelsJson(ids)))

        val avatars = YouTubeApiFallback.channelAvatars(urls)

        assertEquals(30, avatars.size)
        assertEquals("https://img/${ids[0]}.jpg", avatars[urls[0]])
        assertEquals("one request for all 30 channels", 1, server.requestCount)
        assertEquals("one unit for all 30 channels", 1, quota.used())
        assertTrue("handles are left to the website", "https://www.youtube.com/@handle" !in avatars)

        // Asked again: served from the cache, no request and no unit.
        YouTubeApiFallback.channelAvatars(urls.take(5))
        assertEquals(1, server.requestCount)
        assertEquals(1, quota.used())
    }

    @Test
    fun longUploadsFeedLeavesShortsOut() {
        assertEquals(
            "https://www.youtube.com/feeds/videos.xml?playlist_id=ULLFabcdefghijklmnopqrstuv".replace("ULLF", "UULF"),
            FeedParsing.longUploadsFeedUrl("UCabcdefghijklmnopqrstuv")
        )
    }

    @Test
    fun countsUseAPointInEveryLanguage() {
        Locale.setDefault(Locale.GERMANY)
        assertEquals("1.2M", YouTubeRepository.formatCount(1_234_567))
        assertEquals("3.4K", YouTubeRepository.formatCount(3_400))
    }
}
