package com.nexusstream.app.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchedVideosTest {
    @Test fun keepsTheNewestWhenFull() {
        val all = JSONObject()
        for (i in 0 until WatchedVideos.MAX_ENTRIES + 5) WatchedVideos.add(all, "v$i", i.toLong())
        assertEquals(WatchedVideos.MAX_ENTRIES, all.length())
        assertFalse(all.has("v0"))
        assertTrue(all.has("v${WatchedVideos.MAX_ENTRIES + 4}"))
    }

    @Test fun filtersOnlyWatched() {
        val list = listOf("a", "b", "c")
        assertEquals(listOf("a", "c"), WatchedVideos.withoutWatched(list, { it }, setOf("b")))
        assertEquals(list, WatchedVideos.withoutWatched(list, { it }, emptySet()))
    }
}
