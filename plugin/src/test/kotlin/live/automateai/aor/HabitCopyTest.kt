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
}
