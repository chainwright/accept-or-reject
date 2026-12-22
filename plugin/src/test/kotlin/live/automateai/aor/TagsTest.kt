package live.automateai.aor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class TagsTest {
    @Test fun timeoutKeepsTheVisitorNumber() {
        for (n in listOf(3, 7, 12)) assertEquals("V$n", Tags.clean("V$n", n))
    }

    @Test fun typedLettersAndBlockedListAsBefore() {
        assertEquals("AMY", Tags.clean("amy", 5))
        assertEquals("ABC", Tags.clean("a b c d", 5))
        assertEquals("V5", Tags.clean("", 5))
        assertEquals("V5", Tags.clean("SEX", 5))
        assertEquals("V9", Tags.clean("12", 9))
    }

    @Test fun differentVisitorsNeverShareATag() {
        val taken = mutableSetOf<String>()
        for ((raw, n) in listOf("V1" to 1, "V" to 2, "V" to 3, "V2" to 2, "V3" to 3, "ZED" to 4, "ZED" to 5, "V12" to 12, "V" to 6)) {
            val t = Tags.unique(Tags.clean(raw, n), taken)
            assertNotEquals("duplicate $t", true, t in taken)
            taken += t
        }
        assertEquals(9, taken.size)
    }
}
