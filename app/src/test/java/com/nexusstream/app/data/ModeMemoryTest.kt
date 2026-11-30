package com.nexusstream.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ModeMemoryTest {
    private fun song(n: Int) = YTMusicApi.track("id$n".padEnd(11, 'x'), "Song $n", "Artist", "", 200)

    @Test
    fun aSnapshotSurvivesEncodingAndKeepsTheTrackAndPosition() {
        val queue = (0 until 5).map(::song)
        val back = ModeMemory.decode(ModeMemory.encode(ModeMemory.snapshotOf(queue, 3, 42_000, true)!!))
        assertNotNull(back)
        assertEquals("Song 3", back!!.item?.title)
        assertEquals(42_000L, back.positionMs)
        assertEquals(true, back.video)
        assertEquals(5, back.queue.size)
    }

    @Test
    fun longQueuesAreTrimmedAroundTheCurrentTrack() {
        val queue = (0 until 200).map(::song)
        val snapshot = ModeMemory.snapshotOf(queue, 100, 0, false)!!
        assertEquals(60, snapshot.queue.size)
        assertEquals("Song 100", snapshot.item?.title)
    }

    @Test
    fun badInputGivesNothing() {
        assertNull(ModeMemory.snapshotOf(emptyList(), 0, 0, false))
        assertNull(ModeMemory.snapshotOf(listOf(song(1)), 4, 0, false))
        assertNull(ModeMemory.decode("not json"))
        assertNull(ModeMemory.decode(null))
    }
}
