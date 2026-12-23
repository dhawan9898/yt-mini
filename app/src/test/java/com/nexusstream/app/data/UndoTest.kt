package com.nexusstream.app.data

import com.nexusstream.app.model.MediaItemModel
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** "Undo" puts things back exactly where they were, and what counts as "Continue watching". */
class UndoTest {
    private fun item(id: String, live: Boolean = false, short: Boolean = false) = MediaItemModel(
        id = id, title = id, artistOrChannel = "c", audioUrl = "", videoUrl = "", artworkUrl = "",
        durationMs = 100_000L, isLive = live, isShort = short
    )

    @Before fun setUp() { LibraryRepository.resetForTest(); WatchPositions.clear(); WatchedVideos.clear() }
    @After fun tearDown() { LibraryRepository.resetForTest(); WatchPositions.clear(); WatchedVideos.clear() }

    private fun ids(list: List<MediaItemModel>) = list.map { it.id }

    @Test fun removedVideosReturnToTheirPlace() {
        listOf("c", "b", "a").forEach { LibraryRepository.toggleSave(item(it)); LibraryRepository.toggleLike(item(it)); LibraryRepository.recordPlayed(item(it)) }
        val playlist = LibraryRepository.createPlaylist("p", listOf("a", "b", "c").map { item(it) }).id
        fun inPlaylist() = ids(LibraryRepository.playlists.value.first { it.id == playlist }.items)

        val undo = listOf(
            LibraryRepository.removeSaved(item("b")), LibraryRepository.removeLike(item("b")),
            LibraryRepository.removeFromHistory("b"), LibraryRepository.removeFromPlaylist(playlist, "b")
        )
        listOf(ids(LibraryRepository.saved.value), ids(LibraryRepository.liked.value), ids(LibraryRepository.history.value), inPlaylist())
            .forEach { assertEquals(listOf("a", "c"), it) }
        undo.forEach { it() }
        listOf(ids(LibraryRepository.saved.value), ids(LibraryRepository.liked.value), ids(LibraryRepository.history.value), inPlaylist())
            .forEach { assertEquals(listOf("a", "b", "c"), it) }
    }

    @Test fun undoKeepsWhatHappenedInBetween() {
        listOf("b", "a").forEach { LibraryRepository.recordPlayed(item(it)) }
        val undo = LibraryRepository.removeFromHistory("b")
        LibraryRepository.recordPlayed(item("new"))
        LibraryRepository.recordPlayed(item("b"))
        undo()
        assertEquals(listOf("b", "new", "a"), ids(LibraryRepository.history.value))
    }

    @Test fun undoAfterSigningOutDoesNothing() {
        LibraryRepository.toggleSave(item("a"))
        val undo = LibraryRepository.removeSaved(item("a"))
        LibraryRepository.clearAccountData()
        undo()
        assertFalse(LibraryRepository.isSaved("a"))
    }

    @Test fun hidingCanBeUndone() {
        LibraryRepository.hideVideo("x")
        LibraryRepository.hideVideo("y")()
        LibraryRepository.hideChannel("Spam")()
        assertEquals(LibraryRepository.Hidden(videoIds = setOf("x")), LibraryRepository.hidden.value)
    }

    @Test fun unfinishedVideosAreTheOnesLeftPartWay() {
        listOf("half", "barely", "done", "live", "short").forEach { WatchPositions.save(it, 50_000L, 100_000L) }
        WatchPositions.save("barely", 1_000L, 100_000L)
        WatchPositions.save("done", 99_000L, 100_000L)
        val history = listOf(item("live", live = true), item("short", short = true), item("done"), item("barely"), item("half"), item("never"))
        assertEquals(listOf("half"), ids(WatchPositions.unfinished(history)))
        // Weeks later it was given up on.
        assertTrue(WatchPositions.unfinished(history, System.currentTimeMillis() + 30L * 24 * 60 * 60_000).isEmpty())
    }

    @Test fun forgettingAPlaceCanBeUndoneAndIsAnnounced() {
        WatchPositions.save("v", 50_000L, 100_000L)
        val before = WatchPositions.revision.value
        val undo = WatchPositions.forget("v")
        assertEquals(0L, WatchPositions.resumeAt("v"))
        undo()
        assertEquals(50_000L, WatchPositions.resumeAt("v"))
        assertEquals(before + 2, WatchPositions.revision.value)
    }

    /** Home draws before the library is open. Asking for a place then used to wipe every saved one. */
    @Test fun askingBeforeTheLibraryIsOpenKeepsSavedPlaces() {
        fun <T> field(owner: Any, name: String, value: T) =
            owner.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(owner, value)
        val saved = JSONObject().put("old", JSONObject().put("p", 50_000L).put("d", 100_000L).put("t", 1L)).toString()
        field(WatchPositions, "cache", null)
        assertEquals(0f, WatchPositions.fraction("old"))
        val prefs = java.lang.reflect.Proxy.newProxyInstance(
            javaClass.classLoader, arrayOf(android.content.SharedPreferences::class.java)
        ) { _, method, args -> if (method.name == "getString" && args[0] == "blob_watch_positions") saved else null }
        field(LibraryRepository, "prefs", prefs)
        assertEquals(0.5f, WatchPositions.fraction("old"))
    }
}
