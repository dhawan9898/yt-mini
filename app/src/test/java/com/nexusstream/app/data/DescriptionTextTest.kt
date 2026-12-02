package com.nexusstream.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** NewPipe gives descriptions as HTML; the watch page needs plain text (the bug in the report). */
class DescriptionTextTest {

    // Shortened from the description in the bug report.
    private val reported = "You should try this ramen! it can be cook in 10 minutes : )<br><br>Please subscribe! <br>" +
        "<a href=\"https://bit.ly/3yYFp3S\">https://bit.ly/3yYFp3S</a><br><br>[Ingredients / 1 serving]<br>Garlic 10g (1 clove)<br>" +
        "How to cook Japanese rice in rice cooker<br><a href=\"https://www.youtube.com/watch?v=ri_ptcS0zA4&amp;t=0\">How to Cook Japanese Rice with a Rice Cook...</a>" +
        "<br><br>Zojirushi Rice Cooker (Amazon)<br><a href=\"https://amzn.to/3idQyle\">https://amzn.to/3idQyle</a><br><br>Enjoy!"

    @Test
    fun theReportedDescriptionBecomesPlainText() {
        val text = descriptionToPlainText(reported)
        assertFalse("no tags left: $text", text.contains("<"))
        assertFalse("no entities left", text.contains("&amp;"))
        assertTrue(text.startsWith("You should try this ramen! it can be cook in 10 minutes : )\n\nPlease subscribe! \nhttps://bit.ly/3yYFp3S\n\n[Ingredients / 1 serving]\nGarlic 10g (1 clove)\n"))
        // A link YouTube shortened to a cut-off video title becomes its real, tappable address.
        assertTrue(text.contains("How to cook Japanese rice in rice cooker\nhttps://www.youtube.com/watch?v=ri_ptcS0zA4&t=0\n"))
        assertTrue(text.contains("Zojirushi Rice Cooker (Amazon)\nhttps://amzn.to/3idQyle\n\nEnjoy!"))
        assertTrue(text.endsWith("Enjoy!"))
    }

    @Test
    fun timestampsHashtagsAndMentionsKeepTheirText() {
        assertEquals(
            "0:00 Intro\n1:23 Soup #ramen @someone",
            descriptionToPlainText(
                "<a href=\"/watch?v=abcdefghijk&amp;t=0s\">0:00</a> Intro<br>" +
                    "<a href=\"https://www.youtube.com/watch?v=abcdefghijk&amp;t=83s\">1:23</a> Soup " +
                    "<a href=\"/hashtag/ramen\">#ramen</a> <a href=\"/@someone\">@someone</a>"
            )
        )
    }

    @Test
    fun redirectLinksLeadToTheirRealAddress() {
        assertEquals(
            "Shop: https://example.com/a?b=1",
            descriptionToPlainText("Shop: <a href=\"https://www.youtube.com/redirect?event=video_description&amp;q=https%3A%2F%2Fexample.com%2Fa%3Fb%3D1\">https://example.com/a...</a>")
        )
    }

    @Test
    fun entitiesAndPlainTextAreHandled() {
        assertEquals("Tom & Jerry \"quoted\" it's <fine> é", descriptionToPlainText("Tom &amp; Jerry &quot;quoted&quot; it&#39;s &lt;fine&gt; &#xE9;"))
        assertEquals("Already plain\nwith lines", descriptionToPlainText("Already plain\nwith lines"))
        assertEquals("", descriptionToPlainText(""))
        // A dollar sign or backslash in a link is kept as written.
        assertEquals("https://x.com/\$a\\b", descriptionToPlainText("<a href=\"https://x.com/\$a\\b\">https://x.com/\$a\\b</a>"))
    }
}
