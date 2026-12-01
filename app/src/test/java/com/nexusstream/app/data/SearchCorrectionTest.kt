package com.nexusstream.app.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchCorrectionTest {

    private fun response(renderer: String) = JSONObject(
        """{"contents":{"sectionListRenderer":{"contents":[{"itemSectionRenderer":{"contents":[$renderer]}}]}}}"""
    )

    @Test
    fun showingResultsForIsAnAppliedCorrection() {
        val page = YouTubeWeb.parseResults(response(
            """{"showingResultsForRenderer":{"correctedQuery":{"runs":[{"text":"lofi "},{"text":"music"}]},"originalQuery":{"simpleText":"lofi musik"}}}"""
        ))
        assertEquals(YouTubeWeb.Correction("lofi music", applied = true), page.correction)
    }

    @Test
    fun didYouMeanIsASuggestion() {
        val page = YouTubeWeb.parseResults(response(
            """{"didYouMeanRenderer":{"didYouMean":{"runs":[{"text":"Did you mean: "}]},"correctedQuery":{"runs":[{"text":"guitar lessons"}]}}}"""
        ))
        assertEquals(YouTubeWeb.Correction("guitar lessons", applied = false), page.correction)
    }

    @Test
    fun noCorrectionWithoutTheRenderers() {
        assertNull(YouTubeWeb.parseResults(response("""{"messageRenderer":{}}""")).correction)
    }
}
