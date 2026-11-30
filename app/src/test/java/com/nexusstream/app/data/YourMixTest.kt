package com.nexusstream.app.data

import com.nexusstream.app.model.MediaContentType
import com.nexusstream.app.model.MediaItemModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class YourMixTest {
    private fun song(id: String, artist: String) = YTMusicApi.track(id, "T$id", artist, "", 180)

    @Test
    fun seedsComeFromDifferentArtists() {
        val liked = listOf(song("a1", "A"), song("a2", "A"), song("b1", "B"))
        val history = listOf(song("c1", "C"), song("d1", "D"))
        val seeds = YourMix.pickSeeds(liked, history, 3, Random(1))
        assertEquals(3, seeds.size)
        assertEquals(3, seeds.map { it.artistOrChannel }.distinct().size)
    }

    @Test
    fun videosAndCollectionsAreNeverSeeds() {
        val video = song("v1", "V").copy(contentType = MediaContentType.YOUTUBE_VIDEO)
        val album = song("al1", "X").copy(isCollection = true)
        assertTrue(YourMix.pickSeeds(listOf(video, album), emptyList()).isEmpty())
    }

    @Test
    fun interleaveAlternatesAndDropsRepeats() {
        val one = listOf(song("a", "1"), song("b", "1"))
        val two = listOf(song("c", "2"), song("a", "2"), song("d", "2"))
        assertEquals(listOf("a", "c", "b", "d"), YourMix.interleave(listOf(one, two)).map { it.id })
        assertEquals(listOf("c", "b", "d"), YourMix.interleave(listOf(one, two), exclude = setOf("a")).map { it.id })
        assertEquals(2, YourMix.interleave(listOf(one, two), limit = 2).size)
    }
}
