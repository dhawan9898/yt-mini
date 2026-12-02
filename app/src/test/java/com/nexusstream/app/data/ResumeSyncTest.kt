package com.nexusstream.app.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Resume sync: merging the account's watched share into this device's resume points. */
class ResumeSyncTest {
    private val now = 1_000_000_000L
    private val minute = 60_000L

    @Test
    fun accountPlaceIsTakenWhenThereIsNoneHere() {
        val all = WatchPositions.mergeRemote(JSONObject(), "v", percent = 40, durationMs = 600_000L, now = now)!!
        assertEquals(240_000L, WatchPositions.resumeAt(all, "v", 600_000L))
    }

    @Test
    fun aRecentPlaceOnThisDeviceWins() {
        val all = WatchPositions.put(JSONObject(), "v", 100_000L, 600_000L, now - 2 * minute)
        assertNull(WatchPositions.mergeRemote(all, "v", percent = 80, durationMs = 600_000L, now = now))
        assertEquals(100_000L, WatchPositions.resumeAt(all, "v", 600_000L))
    }

    @Test
    fun anOlderPlaceOnThisDeviceIsReplacedByTheAccounts() {
        val all = WatchPositions.put(JSONObject(), "v", 100_000L, 600_000L, now - WatchPositions.RECENT_LOCAL_MS - minute)
        val merged = WatchPositions.mergeRemote(all, "v", percent = 80, durationMs = 600_000L, now = now)!!
        assertEquals(480_000L, WatchPositions.resumeAt(merged, "v", 600_000L))
    }

    @Test
    fun finishedOnTheAccountClearsThePlaceHere() {
        val all = WatchPositions.put(JSONObject(), "v", 100_000L, 600_000L, now - WatchPositions.RECENT_LOCAL_MS - minute)
        val merged = WatchPositions.mergeRemote(all, "v", percent = 100, durationMs = 600_000L, now = now)!!
        assertFalse(merged.has("v"))
    }

    @Test
    fun sameSpotWritesNothing() {
        val all = WatchPositions.put(JSONObject(), "v", 240_000L, 600_000L, now - WatchPositions.RECENT_LOCAL_MS - minute)
        assertNull(WatchPositions.mergeRemote(all, "v", percent = 40, durationMs = 600_000L, now = now))
    }

    @Test
    fun unknownLengthKeepsTheShareUntilPlayed() {
        val all = WatchPositions.mergeRemote(JSONObject(), "v", percent = 50, durationMs = 0L, now = now)!!
        assertEquals(0L, WatchPositions.resumeAt(all, "v", 0L))
        assertEquals(300_000L, WatchPositions.resumeAt(all, "v", 600_000L))
    }

    @Test
    fun zeroPercentIsIgnored() {
        assertNull(WatchPositions.mergeRemote(JSONObject(), "v", percent = 0, durationMs = 600_000L, now = now))
    }

    // ---- reading the overlays ----

    @Test
    fun classicResumeOverlay() {
        val node = JSONObject("""{"thumbnailOverlays":[{"thumbnailOverlayTimeStatusRenderer":{}},{"thumbnailOverlayResumePlaybackRenderer":{"percentDurationWatched":63}}]}""")
        assertEquals(63, InnerTube.watchedPercent(node))
    }

    @Test
    fun lockupProgressBar() {
        val node = JSONObject("""{"contentImage":{"thumbnailViewModel":{"overlays":[{"thumbnailBottomOverlayViewModel":{"progressBar":{"thumbnailOverlayProgressBarViewModel":{"startPercent":27}}}}]}}}""")
        assertEquals(27, InnerTube.watchedPercent(node))
    }

    @Test
    fun noOverlayMeansUnknown() {
        assertNull(InnerTube.watchedPercent(JSONObject("""{"thumbnail":{"thumbnails":[]}}""")))
        assertTrue(InnerTube.watchedPercent(JSONObject("{}")) == null)
    }
}
