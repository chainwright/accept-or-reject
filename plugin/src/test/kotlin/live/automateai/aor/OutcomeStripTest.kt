package live.automateai.aor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ADV-TWIN-7: the card's proof strip, 20 parts of the fight, lit where the visitor's line fired. */
class OutcomeStripTest {
    @Test fun twentyPartsAsFiveHex() {
        assertEquals("", Outcome.strip(emptyList()))
        assertEquals("00000", Outcome.strip(List(200) { false }))
        assertEquals("fffff", Outcome.strip(List(200) { true }))
        assertEquals("80000", Outcome.strip(List(200) { it < 10 }))          // fired only in the first tenth of a second… first twentieth
        assertEquals("00001", Outcome.strip(List(200) { it == 199 }))        // the last tick
        assertEquals("fffff", Outcome.strip(List(7) { true }))               // a 0.7-s KO: every part still maps to a tick
    }

    /** The trading card does not draw the strip, so the link leaves it out and Junie's sentence keeps its bytes. */
    @Test fun stripLeftOutOfTheLinkAndTheSentenceKeepsMore() {
        val url = Qr.card(104, "RAY", "B", "Attack when near and the enemy just dodged, before it can shield again", "me.near && enemy.dodgeCooldown > 0 && me.cooldown < 1 ? 'attack' :",
            "won", 0, 88, "AMY", fired = 17, date = "261209", today = 104, titleToday = 13, lasted = "11.6", commit = "064c830", strip = "a5f03")
        assertTrue(url, !url.contains("&p=") && !url.contains("#v=") && !url.contains("&v="))
        // the 18.12 live cards said "Attack when near…" for this sentence; with the 13 bytes back it keeps more words
        val w = java.net.URLDecoder.decode(url.substringAfter("&w=").replace("+", "%20"), Charsets.UTF_8)
        assertTrue(w, w.split(" ").size >= 8)
        assertTrue("${url.toByteArray().size} bytes", url.toByteArray().size <= Qr.MAX_URL)
    }
}
