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

    // take2 (20.12): ZOE's title line, then MAY's options against her
    private val zoeChamp = """function move(me, enemy) {
  return (
    me.near && enemy.cooldown < 1 ? 'shield' : // Shield when close and the enemy can attack.
    me.near ? 'attack' :
    'forward'
  );
}"""
    private val zoeKeys = setOf("me.near && enemy.cooldown < 1 ? 'shield' :")
    private fun opt(vararg branches: String) = zoeChamp.split("\n").let { l -> (l.take(2) + branches.toList() + l.drop(5)).joinToString("\n") }
    private val shield = "    me.near && enemy.cooldown < 1 ? 'shield' : // Shield when close and the enemy can attack."
    private val attack = "    me.near ? 'attack' :"
    private val dflt = "    'forward'"

    @Test fun parsesKeepAndFireRules() {
        val v = FilmScript.parse("AMY-,ZOE+SHIELD,BEN-,CAL-,MAY+KEEP:ZOE,EVE-fire:zoe,TOM+step in/keep:zoe")
        assertEquals(listOf("AMY", "ZOE", "BEN", "CAL", "MAY", "EVE", "TOM"), v.map { it.tag })
        assertEquals(FilmScript.Visitor("MAY", true, null, keep = "ZOE"), v[4])
        assertEquals(FilmScript.Visitor("EVE", false, null, fire = "ZOE"), v[5])
        assertEquals(FilmScript.Visitor("TOM", true, "STEP IN", keep = "ZOE"), v[6])
        assertEquals(FilmScript.Visitor("ZOE", true, "SHIELD"), v[1])
        // a misspelt rule or two words is a broken entry, not a word
        assertEquals(emptyList<String>(), FilmScript.parse("MAY+KEPT:ZOE,MAY+A/B,MAY+KEEP:ZOEY").map { it.tag })
    }

    @Test fun keepsKnowsReplaceAndShadowBeforeTheFight() {
        // take2's failure: MAY's line on ZOE's condition replaced hers
        assertEquals(false, FilmScript.keeps(zoeKeys, zoeChamp, opt("    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge", attack, dflt)))
        // the same condition inserted above: hers becomes a dead copy and the title prunes it
        assertEquals(false, FilmScript.keeps(zoeKeys, zoeChamp, opt("    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge", shield, attack, dflt)))
        // a different condition above: hers stays, one line lower
        assertEquals(true, FilmScript.keeps(zoeKeys, zoeChamp, opt("    me.near && me.hp < 30 ? 'dodge' : // Dodge when hurt", shield, attack, dflt)))
        // the same condition below hers: the new line is the dead one (kept as the visitor's), hers still stands first
        assertEquals(true, FilmScript.keeps(zoeKeys, zoeChamp, opt(shield, "    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge", attack, dflt)))
        // the starter's line replaced: hers untouched
        assertEquals(true, FilmScript.keeps(zoeKeys, zoeChamp, opt(shield, "    me.near ? 'dodge' : // Dodge when near", dflt)))
        // no line of hers to keep: never "kept"
        assertEquals(false, FilmScript.keeps(emptySet(), zoeChamp, opt(shield, attack, dflt)))
    }

    @Test fun keepRuleChoosesOnlyAnOptionThatKeepsHerLine() {
        val may = FilmScript.Visitor("MAY", true, null, keep = "ZOE")
        assertEquals(1, FilmScript.choose(may, 0.4, 0.0, null, null, true, true))      // both keep: the tests decide
        assertEquals(2, FilmScript.choose(may, 1.0, 0.0, null, null, false, true))     // only B keeps: B, whatever the tests say
        assertEquals(1, FilmScript.choose(may, 0.0, 1.0, null, null, true, false))
        assertEquals(null, FilmScript.choose(may, 1.0, 0.0, null, null, false, false)) // neither: off script
        // no KEEP rule: the keep flags are ignored
        assertEquals(1, FilmScript.choose(may.copy(keep = null), 1.0, 0.0, null, null, false, false))
    }

    @Test fun verdictChecksKeepAndFire() {
        val may = FilmScript.Visitor("MAY", true, null, keep = "ZOE")
        assertEquals(null, FilmScript.verdict(may, "x", true, kept = true))
        assertEquals("ZOE's line is not in the champion's code after the round", FilmScript.verdict(may, "x", true, kept = false))
        assertEquals("ZOE's line is not in the champion's code after the round", FilmScript.verdict(may, "x", true, kept = null))
        assertEquals("the visitor lost", FilmScript.verdict(may, "x", false, kept = true))
        val eve = FilmScript.Visitor("EVE", false, null, fire = "ZOE")
        assertEquals(null, FilmScript.verdict(eve, "x", false, fired = 3))
        assertEquals("ZOE's line did not fire for the champion", FilmScript.verdict(eve, "x", false, fired = 0))
        assertEquals("ZOE's line did not fire for the champion", FilmScript.verdict(eve, "x", false, fired = null))
        assertEquals(null, FilmScript.verdict(FilmScript.Visitor("AMY", false, null), "x", false))   // no rules: not checked
    }

    @Test fun aFireRuleWaitsForALaterRoundWhileHerLineIsAlive() {
        val v = FilmScript.parse("DAN-FIRE:ZOE,EVA-FIRE:ZOE,FIN?")
        assertEquals(true, FilmScript.waits(v[0], v.drop(1), alive = true))
        assertEquals(false, FilmScript.waits(v[0], v.drop(1), alive = false))   // her line is gone: nothing can fire
        assertEquals(false, FilmScript.waits(v[1], v.drop(2), alive = true))    // the last chance
        assertEquals(false, FilmScript.waits(v[2], v, alive = true))            // no FIRE rule of its own
        assertEquals(v[1], FilmScript.due(v[1], met = false))
        assertEquals(FilmScript.Visitor("EVA", true, null, free = true), FilmScript.due(v[1], met = true))
        assertEquals(v[2], FilmScript.due(v[2], met = true))
    }

    @Test fun aFreeRoundPicksToWinAndTakesEitherOutcome() {
        val v = FilmScript.parse("EVA?").single()
        assertEquals(true, v.win); assertEquals(true, v.free)
        assertEquals(2, FilmScript.choose(v, 0.2, 0.8, "a", "b"))
        assertEquals(null, FilmScript.verdict(v, "x", true)); assertEquals(null, FilmScript.verdict(v, "x", false))
        assertEquals(false, FilmScript.parse("FIN+").single().free)
        assertEquals("the visitor lost", FilmScript.verdict(FilmScript.parse("FIN+").single(), "x", false))
    }

    @Test fun firedCountsOnlyTheChampionSide() {
        fun t(a: String?, b: String?) = Tick(0.0, 100, "shield", 1.0, 100, "attack", emptyList(), a, b)
        val ticks = listOf(t("4:5", "3:5"), t("4:5", "4:5"), t("3:5", "4:5"), t(null, "4:5"), t("5:5", null))
        assertEquals(2, FilmScript.firedOn(setOf(3), ticks))    // line index 3 = "line 4" on screen
        assertEquals(3, FilmScript.firedOn(setOf(3, 4), ticks))
        assertEquals(0, FilmScript.firedOn(emptySet(), ticks))
    }

    /** 20.12 takes3 try 1: with -Daor.film set, FilmScript's own init threw (a Regex declared after the list it parses), the
     *  IDE sat idle and the take never started. Unit calls to parse() run after init and never saw it, so: a fresh JVM. */
    @Test fun initParsesTheFilmPropertyInAFreshJvm() {
        val java = java.io.File(System.getProperty("java.home"), "bin/java").path
        val p = ProcessBuilder(java, "-cp", System.getProperty("java.class.path"), "-Daor.film=AMY-,ZOE+SHIELD,MAY+KEEP:ZOE,DAN-FIRE:ZOE",
            FilmScriptInitProbe::class.java.name).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText(); p.waitFor()
        assertEquals("4 ZOE ZOE", out.trim())
    }
}

object FilmScriptInitProbe {
    @JvmStatic fun main(args: Array<String>) = print("${FilmScript.visitors.size} ${FilmScript.visitors[2].keep} ${FilmScript.visitors[3].fire}")
}
