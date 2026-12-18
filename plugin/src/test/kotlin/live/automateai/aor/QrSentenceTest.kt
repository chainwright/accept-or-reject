package live.automateai.aor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** review r9 (hound C2, QR_URLS.txt): Junie's sentence on 4 of 6 cards ended mid-phrase, "…and the enemy has low". It is cut at
 *  a word, never after a word that needs the next one, and ends with "…" so the card says it was cut. */
class QrSentenceTest {
    private val dangling = setOf("a", "an", "the", "and", "or", "of", "to", "when", "is", "has", "your", "with")

    @Test fun wholeWhenItFits() = assertEquals("Shield when near.", Qr.sentence("Shield when near.") { true })

    @Test fun cutAtAWordWithAnEllipsis() {
        val why = "Step forward when near and the enemy attack is about to land"
        for (budget in 10 until why.length) {
            val w = Qr.sentence(why) { it.length <= budget }
            if (w.isEmpty()) continue
            assertTrue("$budget: '$w'", w.length <= budget)
            assertTrue("$budget: '$w' not marked as cut", w.endsWith("…"))
            val body = w.removeSuffix("…")
            assertTrue("$budget: '$w' cuts inside a word", why.startsWith(body) && (why.length == body.length || why[body.length] == ' '))
            assertFalse("$budget: '$w' ends on a dangling word", body.substringAfterLast(' ').lowercase() in dangling)
        }
        assertEquals("Step forward when near…", Qr.sentence(why) { it.length <= 30 })   // r9 card_23: "…when near and the"
    }

    /** the r9 run's sentences through the real card budget: none ends mid-phrase, the link stays ≤ MAX_URL */
    @Test fun theRunsCardsEndCleanly() {
        val cases = listOf(
            Triple("Attack when near and the enemy has low health.", "me.near && enemy.hp < 41 ? 'attack' :", "lost"),
            Triple("Dodge when near and the enemy attack is almost ready.", "me.near && enemy.cooldown < 3 ? 'dodge' :", "lost"),
            Triple("Step forward when near and the enemy just attacked.", "me.near && enemy.cooldown < 1 ? 'forward' :", "lost"),
            Triple("Attack when near and your attack is ready.", "me.near && me.cooldown < 1 ? 'attack' :", "won"))
        for ((why, line, kind) in cases) {
            val url = Qr.card(3, "DOT", "B", why, line, kind, 0, 0, "AMY", fired = 16, date = "261218", today = 3, dealt = 150, lasted = "7.4", strip = "0001f")
            assertTrue("${url.toByteArray().size} bytes: $url", url.toByteArray().size <= Qr.MAX_URL)
            val w = java.net.URLDecoder.decode(url.substringAfter("&w=", ""), Charsets.UTF_8)
            if (w.isEmpty()) continue
            assertTrue("'$w' is neither whole nor marked as cut", w == why || w.endsWith("…"))
            assertFalse("'$w' ends on a dangling word", w.removeSuffix("…").substringAfterLast(' ').lowercase() in dangling)
        }
    }
}
