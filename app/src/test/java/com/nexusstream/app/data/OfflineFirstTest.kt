package com.nexusstream.app.data

import com.nexusstream.app.model.MediaItemModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Disk snapshots, remembered channel ids, the client version and the search first-page rule. */
class OfflineFirstTest {
    @get:Rule val tmp = TemporaryFolder()

    @Before
    fun setUp() {
        DiskCache.initForTest(tmp.newFolder("snapshots"))
        ChannelIds.resetForTest()
    }

    @After
    fun tearDown() = ChannelIds.resetForTest()

    private fun item(id: String) = MediaItemModel(
        id = id, title = "Title $id", artistOrChannel = "Chan", audioUrl = "", videoUrl = "",
        artworkUrl = "https://i.ytimg.com/vi/$id/hqdefault.jpg", durationMs = 61_000L,
        sourceUrl = "https://www.youtube.com/watch?v=$id", channelUrl = "https://www.youtube.com/channel/UC1"
    )

    @Test
    fun snapshotsRoundTripAndExpire() {
        val items = listOf(item("aaaaaaaaaaa"), item("bbbbbbbbbbb"))
        DiskCache.write("home_out_All", LibraryRepository.itemsToJson(items))
        val back = LibraryRepository.itemsFromJson(DiskCache.read("home_out_All", maxAgeMs = 60_000L))
        assertEquals(items.map { it.id }, back.map { it.id })
        assertEquals("Title aaaaaaaaaaa", back[0].title)
        assertEquals(61_000L, back[0].durationMs)
        // Too old: treated as missing.
        assertNull(DiskCache.read("home_out_All", maxAgeMs = 60_000L, now = System.currentTimeMillis() + 120_000L))
    }

    @Test
    fun clearingByPrefixKeepsOtherSnapshots() {
        DiskCache.write("home_in_All", "[]")
        DiskCache.write("subs_feed", "x")
        DiskCache.write("channel_ids", "{}")
        DiskCache.clear("home_")
        DiskCache.clear("subs_")
        assertNull(DiskCache.read("home_in_All", Long.MAX_VALUE))
        assertNull(DiskCache.read("subs_feed", Long.MAX_VALUE))
        assertEquals("{}", DiskCache.read("channel_ids", Long.MAX_VALUE))
    }

    @Test
    fun unreadableSnapshotIsEmptyNotACrash() {
        DiskCache.write("home_out_All", "{not json")
        assertTrue(LibraryRepository.itemsFromJson(DiskCache.read("home_out_All", Long.MAX_VALUE)).isEmpty())
    }

    @Test
    fun handlesAreResolvedOnceAndRememberedOnDisk() {
        var asked = 0
        val resolver: (String) -> String? = { asked++; "UCabcdefghijklmnopqrstuv" }
        assertEquals("UCabcdefghijklmnopqrstuv", ChannelIds.resolve("https://www.youtube.com/@Someone", resolver))
        assertEquals("UCabcdefghijklmnopqrstuv", ChannelIds.resolve("https://m.youtube.com/@someone/", resolver))
        assertEquals("same handle, any spelling: asked once", 1, asked)

        // After a restart the id comes from disk, with no request.
        ChannelIds.resetForTest()
        assertEquals("UCabcdefghijklmnopqrstuv", ChannelIds.cached("https://www.youtube.com/@Someone"))

        // Links that already carry the id never ask.
        assertEquals("UCzzzzzzzzzzzzzzzzzzzzzz", ChannelIds.resolve("https://www.youtube.com/channel/UCzzzzzzzzzzzzzzzzzzzzzz") { error("no request") })
        // A failed or odd answer is not remembered.
        assertNull(ChannelIds.resolve("https://www.youtube.com/@nobody") { null })
        assertNull(ChannelIds.cached("https://www.youtube.com/@nobody"))
    }

    @Test
    fun clientVersionIsReadFromTheWebsiteAndNeverGoesBack() {
        val html = """<script>ytcfg.set({"INNERTUBE_API_KEY":"x","INNERTUBE_CLIENT_VERSION":"2.20261130.01.00","X":1})</script>"""
        assertEquals("2.20261130.01.00", InnerTube.parseWebClientVersion(html))
        assertNull(InnerTube.parseWebClientVersion("<html>nothing here</html>"))
        assertEquals("2.20261130.01.00", InnerTube.newerVersion("2.20261130.01.00", "2.20260301.00.00"))
        assertEquals("an older one is ignored", "2.20260301.00.00", InnerTube.newerVersion("2.20240101.00.00", "2.20260301.00.00"))
        assertEquals("2.20260301.00.00", InnerTube.newerVersion(null, "2.20260301.00.00"))
    }

    @Test
    fun anEmptyFirstSearchPageTriesTheNextWebsitePage() = runBlocking {
        val second = Paged(listOf("result"), null)
        val first = Paged(emptyList<String>()) { Result.success(second) }
        assertEquals(listOf("result"), YouTubeRepository.skipEmptyFirstPage(first).items)

        val full = Paged(listOf("a"), null)
        assertEquals(full, YouTubeRepository.skipEmptyFirstPage(full))
        val empty = Paged(emptyList<String>(), null)
        assertEquals("nothing more: stays empty", empty, YouTubeRepository.skipEmptyFirstPage(empty))
    }
}
