package com.nexusstream.app.ui.youtube

import com.nexusstream.app.data.CommentModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchScreenLogicTest {

    @Test
    fun `chat replay starts again only after a seek`() {
        assertFalse(chatReplaySeeked(-1, 500_000))
        assertFalse(chatReplaySeeked(10_000, 30_000)) // playing on, even at 2x
        assertFalse(chatReplaySeeked(10_000, 8_000))
        assertTrue(chatReplaySeeked(600_000, 100_000))
        assertTrue(chatReplaySeeked(10_000, 400_000))
    }

    @Test
    fun `chat replay waits while it is well ahead of the video`() {
        assertFalse(chatReplayAhead(null, 0))
        assertFalse(chatReplayAhead(20_000, 10_000))
        assertTrue(chatReplayAhead(50_000, 10_000))
    }

    @Test
    fun `trimming never drops messages the video has not reached`() {
        val offsets = (1L..1_000L).toList()
        val kept = trimChatReplay(offsets, positionMs = 400) { it }
        assertEquals(101L, kept.first())
        assertEquals(1_000L, kept.last())
        assertEquals(900, kept.size)
    }

    @Test
    fun `transcript stops following once the reader scrolls away`() {
        assertTrue(followTranscript(-1, emptyList()))
        assertTrue(followTranscript(8, listOf(6, 7, 8, 9)))
        assertFalse(followTranscript(8, listOf(40, 41, 42)))
    }

    @Test
    fun `only a phone held upright releases portrait`() {
        assertTrue(isHeldUpright(0))
        assertTrue(isHeldUpright(350))
        assertFalse(isHeldUpright(90))
        assertFalse(isHeldUpright(270))
        assertFalse(isHeldUpright(-1))
    }

    @Test
    fun `comment keys are unique and survive a comment added above`() {
        fun comment(id: String, text: String) =
            CommentModel(author = "a", avatarUrl = "", text = text, likes = 0, date = "", pinned = false, id = id)
        val loaded = listOf(comment("1", "x"), comment("1", "x"), comment("", "same"), comment("", "same"))
        val keys = commentKeys(loaded)
        assertEquals(4, keys.toSet().size)
        assertEquals(keys, commentKeys(listOf(comment("", "new")) + loaded).drop(1))
    }
}
