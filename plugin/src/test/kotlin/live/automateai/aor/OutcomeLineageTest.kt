package live.automateai.aor

import org.junit.Assert.assertEquals
import org.junit.Test

/** review r8 ADV-01-7: on a new title the left card shows the line of champions, not the right card again. */
class OutcomeLineageTest {
    private fun won(before: List<String>, rival: String) = Outcome(5, "RAY", "B", "Shield.", "me.near ? 'shield' :", "won", 0, 90, rival, 0, 0, "6.7", holdersBefore = before)

    @Test fun firstTitleSaysBeat() = assertEquals("beat KAI", won(listOf("KAI"), "KAI").lineage())
    @Test fun aLineOfThreeHoldersAndTheNewOne() = assertEquals("KAI → DOT → TOM → RAY", won(listOf("KAI", "DOT", "TOM"), "TOM").lineage())
    @Test fun keepsTheLastThree() = assertEquals("DOT → TOM → IVY → RAY", won(listOf("KAI", "DOT", "TOM", "IVY"), "IVY").lineage())
    @Test fun newTitleStrikesTheOldLineNotTheNewOne() {
        val c = Outcome(5, "RAY", "B", "Shield.", "me.near ? 'shield' :", "won", 0, 90, "KAI", 0, 0, "6.7", replaced = "me.near ? 'attack' : // hit").championCard()
        assertEquals("me.near ? 'attack' :", c.line); org.junit.Assert.assertTrue(c.struck); assertEquals("Out: KAI's line. In: Shield.", c.sentence)
    }
    @Test fun anInsertLeavesNoStruckLine() = assertEquals("", won(listOf("KAI"), "KAI").championCard().line)
    @Test fun aDefenceStrikesTheVisitorsLine() {
        val lost = Outcome(5, "RAY", "B", "Shield.", "me.near ? 'shield' :", "lost", 90, 0, "KAI", 1, 8, "6.7")
        org.junit.Assert.assertTrue(lost.pickCard().struck); org.junit.Assert.assertFalse(won(listOf("KAI"), "KAI").pickCard().struck)
    }
    @Test fun tailCarriesIt() = assertEquals("KAI → DOT → RAY · 90 – 0 · 6.7 s", won(listOf("KAI", "DOT"), "DOT").championCard().tail)
}
