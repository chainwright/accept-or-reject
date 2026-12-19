package live.automateai.aor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EvictionTest {
    private val leo = Lineage.Fallen("LEO", "10:05", "10:09", "me.near ? 'attack' :")

    @Test fun heldWrapsPastMidnight() {
        assertEquals(4, Eviction.heldMinutes("10:05", "10:09"))
        assertEquals(7, Eviction.heldMinutes("23:58", "00:05"))
        assertEquals(null, Eviction.heldMinutes("x", "10:00"))
    }

    @Test fun outLabelNamesTheFanAndTheReign() {
        assertEquals("OUT · LEO · held 4 min", Eviction.outLabel(leo, "KAI"))
        assertEquals("OUT · LEO · held <1 min", Eviction.outLabel(leo.copy(to = "10:05"), "KAI"))
        // the starter's line had no fan: the champion who lost the title is the one out
        assertEquals("OUT · KAI", Eviction.outLabel(null, "KAI"))
    }

    @Test fun theReplacedLineIsTheOneThatStoodThere() {
        val amy = Lineage.Fallen("AMY", "09:50", "10:09", "me.near && enemy.cooldown < 1 ? 'shield' :")
        val old = "a\n    me.near ? 'attack' : // swing\nb"
        assertEquals(leo, Eviction.replaced(listOf(amy, leo), old, 1))
        assertEquals(amy, Eviction.replaced(listOf(amy, leo), old, 0))   // an insert: newest fallen
        assertEquals(null, Eviction.replaced(emptyList(), old, 1))
    }

    @Test fun anInsertedLineTakesNoPlace() {
        val old = "a\n    me.near ? 'attack' : // swing\n    'forward'"
        // a new branch above: the swing line is still there one lower, so nothing is out (r10 K4: "OUT · TOM" while TOM's line stayed)
        assertEquals(false, Eviction.tookAPlace(old, "a\n    me.hp < 50 ? 'shield' :\n    me.near ? 'attack' : // swing\n    'forward'", 1))
        // the swing line changed in place: it took that line's place
        assertEquals(true, Eviction.tookAPlace(old, "a\n    me.near ? 'dodge' : // dodge\n    'forward'", 1))
        assertEquals(false, Eviction.tookAPlace(old, old, null))
        assertEquals("NOW ABOVE TOM", Eviction.overLabel("TOM"))
    }

    @Test fun beatRunsOldThenStruckThenTypesAndEndsWithinTheBudget() {
        val f = { t: Long -> Eviction.frame(t, "LEO", "OUT · LEO · held 4 min", "AMY") }
        assertEquals(Eviction.Frame("LEO", Eviction.Look.OLD), f(0))
        assertEquals(Eviction.Look.STRUCK, f(Eviction.STRIKE_MS).look)
        assertEquals("OUT · LEO · held 4 min", f(Eviction.OUT_MS - 1).text)
        assertEquals(Eviction.Frame("←", Eviction.Look.TYPING), f(Eviction.OUT_MS))
        // letters only grow, and the whole tag is on screen before the beat ends
        val typed = (Eviction.OUT_MS until Eviction.TOTAL_MS step 10).map { f(it).text }
        typed.zipWithNext().forEach { (a, b) -> assertTrue("$a -> $b", b.startsWith(a)) }
        assertEquals("← AMY", f(Eviction.TOTAL_MS - 40).text)
        assertEquals(Eviction.Frame("← AMY", Eviction.Look.DONE), f(Eviction.TOTAL_MS))
        assertTrue(Eviction.TOTAL_MS <= 1200)
    }

    @Test fun bannerRepeatsTheBeatBigAndHoldsThenGoes() {
        val b = { t: Long, out: String -> Eviction.banner(t, "SAM", out, "DAN") }
        assertEquals(Eviction.Banner("SAM", false, ""), b(0, "NOW ABOVE SAM"))
        // an insert: gold, never struck; a replaced line: struck
        assertEquals(Eviction.Banner("NOW ABOVE SAM", false, ""), b(Eviction.STRIKE_MS, "NOW ABOVE SAM"))
        assertEquals(true, b(Eviction.STRIKE_MS, "OUT · SAM · held 4 min")!!.struck)
        // the old label stays beside the new tag while it types and through the hold, so both names read together
        assertEquals(Eviction.Banner("NOW ABOVE SAM", false, "← DAN"), b(Eviction.TOTAL_MS, "NOW ABOVE SAM"))
        assertEquals(Eviction.Banner("NOW ABOVE SAM", false, "← DAN"), b(Eviction.TOTAL_MS + Eviction.HOLD_MS - 1, "NOW ABOVE SAM"))
        assertEquals(null, b(Eviction.TOTAL_MS + Eviction.HOLD_MS, "NOW ABOVE SAM"))
        assertTrue(Eviction.BANNER_SCALE >= 2f)
    }
}
