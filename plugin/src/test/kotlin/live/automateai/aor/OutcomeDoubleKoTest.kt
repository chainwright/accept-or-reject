package live.automateai.aor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** review r9 (hound S6 / C1, 13_result, card_13_390): hp 0/0 is a double KO that the champion keeps on the tie. The screen said
 *  "AMY DEFENDS ×1 · beat DOT 0 – 0" and the card "DOT DEALT 150 DAMAGE · AMY HELD ON". */
class OutcomeDoubleKoTest {
    private fun o(champHp: Int, challHp: Int) = Outcome(3, "DOT", "B", "Attack when near and the enemy has low health.", "me.near && enemy.hp < 41 ? 'attack' :",
        "lost", champHp, challHp, "AMY", 1, 8, "7.4", "    me.near && me.cooldown < 1 ? 'attack' :", "Attack when near and your attack is ready.")

    @Test fun bothAtZeroSaysDoubleKoEverywhere() {
        val d = o(0, 0)
        assertTrue(d.doubleKo)
        val card = d.championCard()
        assertEquals("AMY", card.tag)
        assertEquals("DOUBLE KO · STILL CHAMP", card.outcome)   // drawn beside the name: "AMY  DOUBLE KO · STILL CHAMP"
        assertFalse(card.outcome, "DEFENDS" in card.outcome || "HELD ON" in card.outcome)
        assertFalse(card.tail, card.tail.startsWith("beat "))
        assertEquals("DOUBLE KO · STILL CHAMP", d.headerSubs().first)
        assertEquals("DOUBLE KO", d.pickCard().verdict)
        // the card page reads the double KO from s=0-0 (and still gets the damage in g=)
        val url = d.cardUrl()
        assertTrue(url, url.contains("&o=lost&s=0-0&") && url.contains("&g=150&"))
    }

    @Test fun anOrdinaryDefenceIsUnchanged() {
        val l = o(32, 0)
        assertFalse(l.doubleKo)
        assertEquals("DEFENDS ×1", l.championCard().outcome)
        assertEquals("WINNER · DEFENDS ×1", l.headerSubs().first)
        assertEquals("CHALLENGED", l.pickCard().verdict)
    }

    /** the card page (card/index.html) has the same rule: o=lost and s=0-0 → "DOUBLE KO · <CHAMP> KEEPS THE TITLE" */
    @Test fun theCardPageSaysItToo() {
        val html = java.io.File("../card/index.html").readText()
        assertTrue(html.contains("const doubleKo = !won && !stand && mine === 0 && theirs === 0;"))
        assertTrue(html.contains("doubleKo ? 'DOUBLE KO · ' + rival.toUpperCase() + ' KEEPS THE TITLE'"))
        assertTrue("the double KO must be decided before the damage line", html.indexOf("doubleKo ?") < html.indexOf("dealt > 0 ?"))
    }
}
