package com.nexusstream.app

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceSearchTest {
    @Test fun spokenQueryWins() {
        assertEquals("blinding lights", VoiceSearch.queryFrom(" blinding lights ", mapOf("android.intent.extra.title" to "x")))
    }

    @Test fun appNameAtTheEndIsDropped() {
        assertEquals("despacito", VoiceSearch.queryFrom("despacito on yt-mini", emptyMap()))
        assertEquals("lofi beats", VoiceSearch.queryFrom("lofi beats on YT Mini", emptyMap()))
    }

    @Test fun structuredFieldsWhenNoQuery() {
        assertEquals("Yellow Coldplay", VoiceSearch.queryFrom("", mapOf("android.intent.extra.title" to "Yellow", "android.intent.extra.artist" to "Coldplay")))
        assertEquals("Parachutes", VoiceSearch.queryFrom(null, mapOf("android.intent.extra.album" to "Parachutes")))
    }

    @Test fun nothingToSearch() {
        assertEquals("", VoiceSearch.queryFrom(null, emptyMap()))
    }
}
