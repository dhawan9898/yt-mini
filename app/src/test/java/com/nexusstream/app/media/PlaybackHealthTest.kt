package com.nexusstream.app.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PlaybackHealthTest {
    @Before fun setUp() = PlaybackHealth.reset()

    @Test fun threeDifferentVideosFailing() {
        PlaybackHealth.recordFailure("a")
        PlaybackHealth.recordFailure("b")
        assertFalse(PlaybackHealth.broken.value)
        PlaybackHealth.recordFailure("c")
        assertTrue(PlaybackHealth.broken.value)
    }

    @Test fun retriesOfOneVideoDontCount() {
        repeat(5) { PlaybackHealth.recordFailure("a") }
        assertFalse(PlaybackHealth.broken.value)
    }

    @Test fun aWorkingVideoResets() {
        PlaybackHealth.recordFailure("a"); PlaybackHealth.recordFailure("b")
        PlaybackHealth.recordSuccess()
        PlaybackHealth.recordFailure("c")
        assertFalse(PlaybackHealth.broken.value)
    }

    @Test fun dismissedStaysAwayUntilPlaybackWorks() {
        listOf("a", "b", "c").forEach(PlaybackHealth::recordFailure)
        PlaybackHealth.dismiss()
        PlaybackHealth.recordFailure("d")
        assertFalse(PlaybackHealth.broken.value)
        PlaybackHealth.recordSuccess()
        listOf("e", "f", "g").forEach(PlaybackHealth::recordFailure)
        assertTrue(PlaybackHealth.broken.value)
    }
}
