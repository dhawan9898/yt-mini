package com.nexusstream.app.data

import android.content.SharedPreferences
import com.nexusstream.app.model.MediaItemModel
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.lang.reflect.Proxy

class DataSafetyTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Before
    fun reset() = LibraryRepository.resetForTest()

    private fun item(id: String) = MediaItemModel(
        id = id, title = "Title $id", artistOrChannel = "Channel",
        audioUrl = "", videoUrl = "", artworkUrl = "", durationMs = 100_000L
    )

    // ---- account lists that weren't read in full ----

    @Test
    fun aPartlyReadListOnlyAddsToWhatIsHere() {
        val local = listOf(item("a"), item("b"))
        assertEquals(listOf("c", "a", "b"), LibraryRepository.keepUnread(listOf(item("c"), item("a")), local, false).map { it.id })
        assertEquals(listOf("c"), LibraryRepository.keepUnread(listOf(item("c")), local, true).map { it.id })
    }

    @Test
    fun aPageWithoutVideosIsOnlyEmptyWhenItSaysSo() {
        val videos = JSONObject("""{"contents":{"playlistVideoListRenderer":{"contents":[{"playlistVideoRenderer":{}}]}}}""")
        val empty = JSONObject("""{"contents":{"itemSectionRenderer":{"contents":[{"messageRenderer":{}}]}}}""")
        val newLayout = JSONObject("""{"contents":{"itemSectionRenderer":{"contents":[{"lockupViewModel":{}}]}}}""")
        val unknown = JSONObject("""{"contents":{}}""")
        val cutShort = JSONObject("""{"onResponseReceivedActions":[]}""")

        assertTrue(AccountApi.pageWasRead(videos, firstPage = true, next = null))
        assertTrue(AccountApi.pageWasRead(empty, firstPage = true, next = null))
        assertFalse(AccountApi.pageWasRead(newLayout, firstPage = true, next = null))
        assertFalse(AccountApi.pageWasRead(unknown, firstPage = true, next = null))
        assertFalse(AccountApi.pageWasRead(cutShort, firstPage = false, next = null))
        assertTrue(AccountApi.pageWasRead(cutShort, firstPage = false, next = "MORE"))
    }

    // ---- restore and import ----

    @Test
    fun aDamagedEntryOrMissingListKeepsTheRest() {
        LibraryRepository.toggleSave(item("s1"))
        LibraryRepository.toggleLike(item("l1"))
        val backup = JSONObject(LibraryRepository.exportBackup())
        backup.getJSONArray("saved").put(JSONObject().put("id", "no-title"))
        backup.remove("liked")

        assertTrue(LibraryRepository.importBackup(backup.toString()))
        assertEquals(listOf("s1"), LibraryRepository.saved.value.map { it.id })
        assertEquals(listOf("l1"), LibraryRepository.liked.value.map { it.id })
    }

    @Test
    fun aBackupFromANewerVersionIsRefused() {
        LibraryRepository.toggleSave(item("keep"))
        assertFalse(LibraryRepository.importBackup("""{"app":"NexusStream","format":2,"saved":[]}"""))
        assertEquals(listOf("keep"), LibraryRepository.saved.value.map { it.id })
    }

    @Test
    fun restoredPlaylistsTheAccountNoLongerHasStayOnTheDevice() {
        val playlists = listOf(
            Playlist("yt:GONE", "Gone", listOf(item("a")), "GONE", "PRIVATE"),
            Playlist("yt:HERE", "Here", listOf(item("b")), "HERE", "PRIVATE"),
            Playlist("own", "Never restored", emptyList(), "OTHER", "PRIVATE")
        )
        val out = LibraryRepository.detachMissing(playlists, setOf("yt:GONE", "yt:HERE"), onAccount = setOf("HERE"))
        assertEquals("", out[0].remoteId)
        assertNotEquals("yt:GONE", out[0].id)
        assertFalse(out[0].id.startsWith("yt:"))
        assertEquals(listOf("a"), out[0].items.map { it.id })
        assertEquals(playlists[1], out[1])
        assertEquals(playlists[2], out[2])
    }

    @Test
    fun importHistoryReportsOnlyWhatIsKept() {
        assertEquals(300, LibraryRepository.importHistory((1..400).map { item("v$it") }))
        assertEquals(300, LibraryRepository.history.value.size)
    }

    @Test
    fun clearingWatchHistoryForgetsPlacesToo() {
        LibraryRepository.recordPlayed(item("seen"))
        WatchPositions.save("seen", 50_000L, 100_000L)
        WatchedVideos.markFinished("seen")

        LibraryRepository.clearWatchHistory()

        assertEquals(0L, WatchPositions.resumeAt("seen"))
        assertEquals(0f, WatchPositions.fraction("seen"))
        assertFalse(WatchedVideos.isWatched("seen"))
    }

    // ---- blobs in their own file ----

    private class FakePrefs {
        val values = HashMap<String, String>()
        private lateinit var editor: SharedPreferences.Editor
        val prefs: SharedPreferences = proxy(SharedPreferences::class.java) { name, args ->
            when (name) {
                "getString" -> values[args[0]] ?: args[1]
                "contains" -> args[0] in values
                "edit" -> editor
                else -> null
            }
        }

        init {
            editor = proxy(SharedPreferences.Editor::class.java) { name, args ->
                if (name == "putString") values[args[0] as String] = args[1] as String
                if (name == "commit") true else if (name == "apply") null else editor
            }
        }

        private fun <T> proxy(type: Class<T>, answer: (String, Array<out Any?>) -> Any?): T = type.cast(
            Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args -> answer(method.name, args ?: emptyArray()) }
        )!!
    }

    @Test
    fun blobsMoveOutOfTheLibraryFileWithoutLoss() {
        val library = FakePrefs()
        val blobs = FakePrefs()
        library.values["blob_places"] = "old"
        LibraryRepository.useStoresForTest(library.prefs, blobs.prefs)

        assertEquals("old", LibraryRepository.loadBlob("places"))
        LibraryRepository.saveBlob("places", "")
        assertEquals("", LibraryRepository.loadBlob("places"))
        assertEquals("", blobs.values["blob_places"])
        assertEquals("the library file is not written", "old", library.values["blob_places"])
        LibraryRepository.resetForTest()
    }

    // ---- caches and lookups ----

    @Test
    fun feedChannelsPutTheBellFirstAndReadMoreThanThirty() {
        val subs = (1..200).map { LibraryRepository.ChannelSub("c$it", "", notifyLevel = NotifyLevel.PERSONALIZED) } +
            LibraryRepository.ChannelSub("bell", "", notifyLevel = NotifyLevel.ALL)
        val read = YouTubeRepository.feedChannels(subs)
        assertEquals("bell", read.first().name)
        assertEquals(150, read.size)
        assertEquals(41, YouTubeRepository.feedChannels(subs.takeLast(41)).size)
    }

    @Test
    fun restrictedModeDropsCachedFeeds() {
        AppSettings.setRestrictedMode(false)
        YouTubeRepository.seedVideoFeedForTest("All", listOf(item("a")))
        assertNotNull(YouTubeRepository.cachedVideoFeed("All"))
        AppSettings.setRestrictedMode(true)
        assertNull(YouTubeRepository.cachedVideoFeed("All"))
        AppSettings.setRestrictedMode(false)
    }

    @Test
    fun aChannelPictureIsAskedAgainOnlyAfterAWhile() {
        assertTrue(ChannelAvatars.shouldAsk("retry-test", 1_000L))
        assertFalse(ChannelAvatars.shouldAsk("retry-test", 2_000L))
        assertTrue(ChannelAvatars.shouldAsk("retry-test", 1_000L + 5 * 60_000L))
    }

    @Test
    fun parallelWritesNeverMixTwoSnapshots() {
        DiskCache.initForTest(folder.newFolder("snapshots"))
        val payloads = ('a'..'h').map { it.toString().repeat(200_000) }
        DiskCache.write("same", payloads[0])
        val threads = payloads.map { text -> Thread { repeat(20) { DiskCache.write("same", text) } } }
        threads.forEach { it.start() }
        repeat(100) { assertTrue(DiskCache.read("same", Long.MAX_VALUE) in payloads) }
        threads.forEach { it.join() }
        assertTrue(DiskCache.read("same", Long.MAX_VALUE) in payloads)
    }

    @Test
    fun answersThatAreNotAnswersAreNotKept() {
        assertNull(SponsorBlockApi.parseOrNull("<html>Sign in to Wi-Fi</html>"))
        assertEquals(emptyList<SponsorSegment>(), SponsorBlockApi.parseOrNull("[]"))
        assertFalse(LiveChat.isChat(JSONObject("{}")))
        assertTrue(LiveChat.isChat(JSONObject("""{"continuationContents":{"liveChatContinuation":{}}}""")))
    }

    @Test
    fun aTimedOutTvCommandIsNotSentTwice() {
        assertFalse(TvLink.shouldRebind(java.net.SocketTimeoutException()))
        assertTrue(TvLink.shouldRebind(IllegalStateException("TV link failed (410)")))
    }
}
