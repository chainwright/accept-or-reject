package live.automateai.aor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** review r8: on a loss the card's big number is the damage dealt. A champion with 2 defences before this fight started at
 *  150 − 16 = 134; it ends at 96, so the visitor's line dealt 38. reign = 3 after this defence (as Game passes it). */
class OutcomeDealtTest {
    private fun lost(reign: Int, champHp: Int) = Outcome(7, "MAY", "B", "Shield up close.", "me.near ? 'shield' :", "lost", champHp, 0, "IVY", reign, Engine.tired(reign), "9.8")

    @Test fun dealtCountsFromTheTiredStart() {
        assertEquals(38, lost(3, 96).dealt)
        assertEquals(150 - 2, lost(1, 2).dealt)          // first defence: started at full 150
        assertTrue(lost(3, 96).cardUrl().contains("&g=38&l=9.8&"))
    }

    @Test fun noDamageNumberOnAWinOrAStandoff() {
        val won = Outcome(6, "LEO", "A", "Attack.", "me.near ? 'attack' :", "won", 0, 50, "KAI", 0, 0, "7.0")
        val st = Outcome(9, "DOT", "A", "Forward.", "x ? 'forward' :", "standoff", 150, 150, "LEO", 2, 16, "5.1")
        assertEquals(-1, won.dealt); assertEquals(-1, st.dealt)
        assertTrue(!won.cardUrl().contains("&g=") && !st.cardUrl().contains("&g="))
    }
}
