package live.automateai.aor

import org.junit.Assert.assertEquals
import org.junit.Test

class FilmScriptTest {
    @Test fun parsesTagsSignsAndWords() {
        val v = FilmScript.parse("AMY-, zoe+dodge ,BEN-,bad entry,MAY+")
        assertEquals(listOf("AMY", "ZOE", "BEN", "MAY"), v.map { it.tag })
        assertEquals(listOf(false, true, false, true), v.map { it.win })
        assertEquals("DODGE", v[1].word)
        assertEquals(null, v[0].word)
        assertEquals(emptyList<FilmScript.Visitor>(), FilmScript.parse(null))
    }

    @Test fun winnerPicksTheOptionTheTestsFavour() {
        val win = FilmScript.Visitor("ZOE", true, "DODGE"); val lose = FilmScript.Visitor("AMY", false, null)
        assertEquals(2, FilmScript.choose(win, 0.2, 1.0, "WHEN KAI SWINGS: YOU DODGE", "WHEN KAI SWINGS: YOU STEP IN"))
        assertEquals(1, FilmScript.choose(lose, 0.2, 1.0, null, null))
        assertEquals(1, FilmScript.choose(win, 0.8, null, null, null))   // unknown counts as 0
    }

    @Test fun tieFallsBackToTheWord() {
        val win = FilmScript.Visitor("ZOE", true, "DODGE")
        assertEquals(2, FilmScript.choose(win, 0.6, 0.6, "YOU STEP IN", "YOU DODGE"))
        assertEquals(1, FilmScript.choose(win.copy(win = false), 0.6, 0.6, "YOU STEP IN", "YOU DODGE"))
        assertEquals(1, FilmScript.choose(win.copy(word = null), 0.6, 0.6, "YOU STEP IN", "YOU DODGE"))
    }

    @Test fun verdictFlagsOffScriptRounds() {
        val zoe = FilmScript.Visitor("ZOE", true, "DODGE"); val amy = FilmScript.Visitor("AMY", false, null)
        assertEquals(null, FilmScript.verdict(zoe, "WHEN KAI SWINGS: YOU DODGE | Dodge when near", true))
        assertEquals("the visitor lost", FilmScript.verdict(zoe, "YOU DODGE", false))
        assertEquals(true, FilmScript.verdict(zoe, "Shield when near and the enemy is ready", true)!!.startsWith("the picked option is not DODGE"))
        assertEquals(null, FilmScript.verdict(amy, "anything", false))
        assertEquals("the visitor won", FilmScript.verdict(amy, "anything", true))
    }
}
