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

    @Test fun onlyTheSwipedCopyLeavesAPlaylistAndReturns() {
        val playlist = LibraryRepository.createPlaylist("p", listOf("a", "b", "a", "c").map { item(it) }).id
        fun now() = ids(LibraryRepository.playlists.value.first { it.id == playlist }.items)
        val undo = LibraryRepository.removeFromPlaylist(playlist, "a", copy = 1)
        assertEquals(listOf("a", "b", "c"), now())
        undo()
        assertEquals(listOf("a", "b", "a", "c"), now())
    }

    @Test fun movingACopyAddressesThatCopyOnTheAccount() {
        // The second "a" goes to the top.
        assertEquals(2 to null, LibraryRepository.accountMove(listOf("a", "b", "a", "c"), listOf("a", "a", "b", "c"), 0, 1))
        // The first "a" goes behind the second.
        assertEquals(0 to 2, LibraryRepository.accountMove(listOf("a", "b", "a", "c"), listOf("b", "a", "a", "c"), 2, 0))
        // Added back at the end, then moved to its old place after "b".
        assertEquals(3 to 1, LibraryRepository.accountMove(listOf("a", "b", "c", "a"), listOf("a", "b", "a", "c"), 2, null))
        assertEquals(null, LibraryRepository.accountMove(listOf("b"), listOf("a", "b"), 0, 0))
    }

    @Test fun aSyncDoesNotBringBackWhatWasRemovedFromHistory() {
        val account = listOf("a", "b", "c").map { item(it) }
        account.forEach { LibraryRepository.recordPlayed(it) }
        val undo = LibraryRepository.removeFromHistory("b")
        assertEquals(listOf("a", "c"), ids(LibraryRepository.withoutRemoved(account)))
        undo()
        assertEquals(listOf("a", "b", "c"), ids(LibraryRepository.withoutRemoved(account)))
        LibraryRepository.clearWatchHistory()
        assertTrue(LibraryRepository.withoutRemoved(account).isEmpty())
        LibraryRepository.recordPlayed(item("c"))
        assertEquals(listOf("c"), ids(LibraryRepository.withoutRemoved(account)))
    }

    @Test fun aSyncDoesNotBringBackAForgottenPlace() {
        val later = System.currentTimeMillis() + 60 * 60_000L
        val all = JSONObject().put("v", JSONObject().put("gone", 50).put("t", 1L))
        assertEquals(null, WatchPositions.mergeRemote(all, "v", 50, 100_000L, later))
        assertEquals(80_000L, WatchPositions.mergeRemote(all, "v", 80, 100_000L, later)!!.getJSONObject("v").getLong("p"))
    }

    @Test fun clearingAlsoCoversWhatOnlyTheAccountListed() {
        LibraryRepository.recordPlayed(item("a"))
        LibraryRepository.clearWatchHistory()
        LibraryRepository.setHistoryCleared(true) // As when signed in.
        LibraryRepository.recordPlayed(item("new"))
        val account = listOf("new", "a", "older").map { item(it) }
        LibraryRepository.finishClearing(account, setOf("new"))
        assertEquals(listOf("new"), ids(LibraryRepository.withoutRemoved(account)))
        // Only once: what is watched elsewhere later shows up.
        LibraryRepository.finishClearing(listOf(item("tv")), emptySet())
        assertEquals(listOf("tv"), ids(LibraryRepository.withoutRemoved(listOf(item("tv")))))
    }

    @Test fun clearingWhileSignedOutLeavesALaterAccountAlone() {
        LibraryRepository.recordPlayed(item("a"))
        LibraryRepository.clearWatchHistory()
        val account = listOf("a", "older").map { item(it) }
        LibraryRepository.finishClearing(account, emptySet())
        assertEquals(listOf("older"), ids(LibraryRepository.withoutRemoved(account)))
    }
}
