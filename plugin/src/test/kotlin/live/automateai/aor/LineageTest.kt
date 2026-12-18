package live.automateai.aor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LineageTest {
    private fun bot(vararg branches: String) = (listOf("// header", "function move(me, enemy) {", "  return (") +
        branches.map { "    $it" } + listOf("    'forward'", "  );", "}")).joinToString("\n")

    private val kai = bot("me.near ? 'attack' :")
    private val ray = bot("me.near && enemy.cooldown < 1 ? 'shield' : // Shield when it is ready.", "me.near ? 'attack' :")
    private val ivy = bot("me.near && enemy.cooldown < 1 ? 'shield' : // a new comment", "me.near && me.cooldown < 1 ? 'attack' :", "me.near ? 'attack' :")
    private val ben = bot("me.near && enemy.cooldown < 2 ? 'dodge' :", "me.near && me.cooldown < 1 ? 'attack' :", "me.near ? 'attack' :")

    private fun fresh() = Lineage(File.createTempFile("lineage", ".tsv").apply { delete(); deleteOnExit() })

    @Test fun starterLinesHaveNoAuthor() = assertEquals(emptyMap<Int, Lineage.Author>(), fresh().authors(kai))

    @Test fun eachTitleAddsItsFanAndKeepsTheOthers() {
        val l = fresh()
        assertEquals(emptyList<Lineage.Fallen>(), l.crown(kai, ray, 3, "RAY", "10:09"))
        l.crown(ray, ivy, 4, "IVY", "10:20")
        // RAY's line survives a comment change; IVY's line is new; the starter's last branch has no author
        assertEquals(mapOf(3 to Lineage.Author("RAY", "10:09"), 4 to Lineage.Author("IVY", "10:20")), l.authors(ivy))
        assertEquals("2 lines picked by 2 fans", l.credit(ivy))
    }

    @Test fun aReplacedLineFallsWithItsLifetime() {
        val l = fresh()
        l.crown(kai, ray, 3, "RAY", "10:09"); l.crown(ray, ivy, 4, "IVY", "10:20")
        val fallen = l.crown(ivy, ben, 3, "BEN", "10:41")   // BEN's dodge replaced RAY's shield
        assertEquals(listOf(Lineage.Fallen("RAY", "10:09", "10:41", "me.near && enemy.cooldown < 1 ? 'shield' :")), fallen)
        assertEquals(fallen, l.graveyard())
        assertEquals(mapOf(3 to Lineage.Author("BEN", "10:41"), 4 to Lineage.Author("IVY", "10:20")), l.authors(ben))
        assertTrue(l.credit(ben), l.credit(ben) == "2 lines picked by 2 fans")
    }

    @Test fun survivesARestart() {
        val f = File.createTempFile("lineage", ".tsv").apply { delete(); deleteOnExit() }
        Lineage(f).crown(kai, ray, 3, "RAY", "10:09")
        assertEquals(mapOf(3 to Lineage.Author("RAY", "10:09")), Lineage(f).authors(ray))
    }
}
