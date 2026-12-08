package com.nexusstream.app.data

import com.nexusstream.app.data.MusicVideoMatch.Candidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MusicVideoMatchTest {
    private val title = "Anjanadri Theme Song (From \"HanuMan\") [Telugu]"

    @Test fun queryUsesTitleFilmAndFirstArtist() {
        assertEquals("Anjanadri Theme Song", MusicVideoMatch.cleanTitle(title))
        assertEquals("HanuMan", MusicVideoMatch.film(title))
        assertEquals("Anjanadri Theme Song HanuMan GowraHari", MusicVideoMatch.query(title, "GowraHari, Saicharan Bhaskaruni, Siva Sakthi Datta"))
    }

    @Test fun picksTheRealVideoOverLyricAndAudioUploads() {
        val picked = MusicVideoMatch.pick(
            listOf(
                Candidate("songsongsog", "Anjanadri Theme Song", 118_000L),          // the song itself
                Candidate("lyriclyricl", "Anjanadri Theme Song Lyrical | HanuMan", 120_000L),
                Candidate("audioaudioa", "Anjanadri - Full Audio Song | HanuMan", 118_000L),
                Candidate("videovideov", "Anjanadri Theme Video Song | HanuMan | Teja Sajja", 125_000L),
                Candidate("otherother1", "HanuMan Trailer", 150_000L)
            ),
            songId = "songsongsog", title = title, durationMs = 118_000L
        )
        assertEquals("videovideov", picked?.id)
    }

    @Test fun nothingWhenTitlesOrLengthsDontMatch() {
        assertNull(MusicVideoMatch.pick(listOf(Candidate("otherother1", "HanuMan Trailer", 118_000L)), "songsongsog", title, 118_000L))
        assertNull(MusicVideoMatch.pick(listOf(Candidate("longlonglon", "Anjanadri Theme Song 1 hour loop", 3_600_000L)), "songsongsog", title, 118_000L))
    }
}
