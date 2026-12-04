package com.nexusstream.app.ui

import com.nexusstream.app.ui.components.StatsForNerds
import org.junit.Assert.assertEquals
import org.junit.Test

class StatsForNerdsTest {
    private val base = StatsForNerds.Snapshot(
        videoId = "dQw4w9WgXcQ", width = 1920, height = 1080, frameRate = 30f,
        videoCodec = "vp09.00.40.08", videoBitrate = 2_500_000, audioCodec = "opus", audioSampleRate = 48_000,
        audioBitrate = 128_000, audioChannels = 2, bufferMs = 12_340, droppedFrames = 3, renderedFrames = 997,
        speed = 1.25f, volumePercent = 100
    )

    @Test fun formatsLikeYouTube() {
        val lines = StatsForNerds.lines(base).toMap()
        assertEquals("1920x1080@30", lines["Current / Optimal Res"])
        assertEquals("vp09.00.40.08 (2500 kbps) / opus (128 kbps)", lines["Codecs"])
        assertEquals("48000 Hz, stereo", lines["Audio"])
        assertEquals("12.34 s", lines["Buffer Health"])
        assertEquals("3 dropped of 1000", lines["Dropped Frames"])
        assertEquals("100% / 1.25x", lines["Volume / Speed"])
    }

    @Test fun unknownValuesShowDashes() {
        val lines = StatsForNerds.lines(base.copy(width = 0, videoCodec = null, audioCodec = null, audioSampleRate = 0, speed = 1f)).toMap()
        assertEquals("—", lines["Current / Optimal Res"])
        assertEquals("—", lines["Codecs"])
        assertEquals("—", lines["Audio"])
        assertEquals("100% / 1x", lines["Volume / Speed"])
    }
}
