package live.automateai.aor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HabitCopyTest {
    @Test fun becauseLineFromThePickedTag() {
        assertEquals("beat KAI's habit · when KAI swings, you shield", HabitCopy.because("KAI", "WHEN {who} SWINGS: YOU SHIELD", true))
        assertEquals("LEO's habit held · when LEO steps in, you back off", HabitCopy.because("LEO", "WHEN {who} STEPS IN: YOU BACK OFF", false))
        assertNull(HabitCopy.because("KAI", null, true))   // no tag: the old result line stays
    }

    @Test fun visitorCardLabelFromThePickedTag() {
        assertEquals("A · YOU SHIELD WHEN KAI SWINGS", HabitCopy.label("A", "WHEN KAI SWINGS: YOU SHIELD"))
        assertEquals("B · YOU BACK OFF WHEN LEO STEPS IN", HabitCopy.label("B", "WHEN LEO STEPS IN: YOU BACK OFF"))
        assertNull(HabitCopy.label("A", null)); assertNull(HabitCopy.label("A", "something else"))
        // the outcome hands it to the visitor card; without a tag the old "ACCEPTED A · REJECTED B" stays
        val o = Outcome(3, "LEO", "A", "Shield when near.", "me.near ? 'shield' :", "won", 0, 102, "KAI", 0, 0, "10.5", "", "", habitTag = "WHEN KAI SWINGS: YOU SHIELD")
        assertEquals("A · YOU SHIELD WHEN KAI SWINGS", o.pickCard().label)
        assertNull(Outcome(3, "LEO", "A", "Shield when near.", "me.near ? 'shield' :", "won", 0, 102, "KAI", 0, 0, "10.5", "", "").pickCard().label)
    }
}
