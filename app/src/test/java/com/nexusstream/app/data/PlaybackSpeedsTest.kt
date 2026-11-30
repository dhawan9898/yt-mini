package com.nexusstream.app.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSpeedsTest {
    @Test
    fun aChosenSpeedIsStoredAndNormalSpeedForgotten() {
        val all = PlaybackSpeeds.put(JSONObject(), "abcdefghijk", 1.5f, 1L)
        assertEquals(1.5, all.getJSONObject("abcdefghijk").getDouble("s"), 0.001)
        PlaybackSpeeds.put(all, "abcdefghijk", 1f, 2L)
        assertFalse(all.has("abcdefghijk"))
    }

    @Test
    fun theOldestEntriesGoFirstWhenFull() {
        val all = JSONObject()
        for (i in 0..300) PlaybackSpeeds.put(all, "v$i", 1.25f, i.toLong())
        assertEquals(300, all.length())
        assertFalse(all.has("v0"))
        assertTrue(all.has("v300"))
    }
}
