package com.nexusstream.app.media

import com.nexusstream.app.data.SponsorSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SponsorSkipperTest {
    private val segments = listOf(
        SponsorSegment("a", "sponsor", 10_000, 20_000),
        SponsorSegment("b", "outro", 50_000, 60_000)
    )

    @Test
    fun findsTheSegmentAPositionIsIn() {
        assertEquals("a", SponsorSkipper.segmentAt(segments, 10_000)?.uuid)
        assertEquals("b", SponsorSkipper.segmentAt(segments, 55_000)?.uuid)
        assertNull(SponsorSkipper.segmentAt(segments, 9_999))
        assertNull(SponsorSkipper.segmentAt(segments, 30_000))
        // The last 350 ms of a segment are left alone.
        assertNull(SponsorSkipper.segmentAt(segments, 19_700))
        assertNull(SponsorSkipper.segmentAt(emptyList(), 15_000))
    }
}
