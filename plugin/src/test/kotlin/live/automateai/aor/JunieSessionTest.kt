package live.automateai.aor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JunieSessionTest {
    // the lines exactly as lane.js wrote them in the 09.12 live run (JSON.stringify keeps ✓ and · as they are)
    private val log = listOf(
        """{"t":7.5,"say":"asked Junie for two one-line changes · 2 runs at once"}""",
        """{"t":15.8,"say":"run 1 · wrote bot_A.js"}""",
        """{"t":22.9,"say":"run 1 · 5 test fights: one wins 5/5, the other 0/5 ✓"}""",
        """{"t":22.9,"say":"run 2 · not used: same action (\"shield\")"}""",
        "", "garbage",
        """{"t":22.9,"say":"ready · LIVE pair, written and tested in 15 s"}""",
    )

    @Test fun readsEveryStepAndSkipsJunk() {
        val rows = JunieSession.parse(log)
        assertEquals(5, rows.size)
        assertEquals("run 2 · not used: same action (\"shield\")", rows[3].say)
        assertTrue(rows[2].good && rows[3].bad && rows[4].ready && rows[4].good)
    }

    @Test fun timeColumnIsFixedWidth() {
        val rows = JunieSession.parse(log)
        assertEquals("  7.5 s   asked Junie for two one-line changes · 2 runs at once", JunieSession.line(rows[0]))
        assertEquals(" 15.8 s   run 1 · wrote bot_A.js", JunieSession.line(rows[1]))
    }
    @Test fun wroteIsTheNewestFileLine() {
        val rows = JunieSession.parse(listOf(
            "{\"t\": 1.0, \"say\": \"asked Junie for two one-line changes · 2 runs at once\"}",
            "{\"t\": 9.1, \"say\": \"run 1 · bot_A.js: me.near ? 'shield' :\"}",
            "{\"t\": 11.4, \"say\": \"run 2 · bot_B.js: me.near && enemy.cooldown < 1 ? 'dodge' :\"}"))
        org.junit.Assert.assertEquals("bot_B.js: me.near && enemy.cooldown < 1 ? 'dodge' :", JunieSession.wrote(rows))
        org.junit.Assert.assertNull(JunieSession.wrote(rows.take(1)))
    }

    /** review r9 00_ready: four red rows "run 1 · stopped at the 45-s limit / not used: missing file" on the fan's first screen */
    @Test fun failedRunsFoldIntoOneGreyRow() {
        val rows = JunieSession.parse(listOf(
            """{"t": 9.1, "say": "asked Junie for two one-line changes · 2 runs at once"}""",
            """{"t": 54.1, "say": "run 1 · stopped at the 45-s limit"}""",
            """{"t": 54.1, "say": "run 1 · not used: missing file"}""",
            """{"t": 54.1, "say": "run 2 · stopped at the 45-s limit"}""",
            """{"t": 54.1, "say": "run 2 · not used: missing file"}""",
            """{"t": 55.5, "say": "+ me.near && enemy.cooldown < 1 ? 'dodge' :"}""",
            """{"t": 55.5, "say": "ready · a pair Junie wrote earlier, tested again on this champion"}"""))
        val v = JunieSession.view(rows)
        assertEquals(listOf("asked Junie for two one-line changes · 2 runs at once", "2 drafts not used",
            "+ me.near && enemy.cooldown < 1 ? 'dodge' :", "ready · a pair Junie wrote earlier, tested again on this champion"), v.map { it.say })
        assertTrue(v.none { it.bad })
        assertTrue(v[1].note && !v[1].good)
        // one failed run is one draft; a clean session is untouched
        assertEquals("1 draft not used", JunieSession.view(rows.take(3)).last().say)
        assertEquals(rows.take(1), JunieSession.view(rows.take(1)))
    }

    /** live check 18.12 run 2: a run that exits fast and writes nothing still said "Junie finished in 3.0 s" above the grey row */
    @Test fun aFailedRunFoldsWholeWithItsFinishLine() {
        val rows = JunieSession.parse(listOf(
            """{"t": 0.4, "say": "asked Junie for two one-line changes · 2 runs at once"}""",
            """{"t": 3.0, "say": "run 1 · Junie finished in 3.0 s"}""",
            """{"t": 3.0, "say": "run 1 · not used: missing file"}""",
            """{"t": 3.1, "say": "run 2 · Junie finished in 3.1 s"}""",
            """{"t": 3.1, "say": "run 2 · not used: missing file"}""",
            """{"t": 3.4, "say": "ready · a pair Junie wrote earlier, tested again on this champion"}"""))
        assertEquals(listOf("asked Junie for two one-line changes · 2 runs at once", "2 drafts not used",
            "ready · a pair Junie wrote earlier, tested again on this champion"), JunieSession.view(rows).map { it.say })
        // a good run next to a failed one keeps its own lines
        val mixed = JunieSession.parse(listOf(
            """{"t": 0.4, "say": "asked Junie for two one-line changes · 2 runs at once"}""",
            """{"t": 9.0, "say": "run 1 · bot_A.js: me.near ? 'shield' :"}""",
            """{"t": 12.0, "say": "run 1 · Junie finished in 12.0 s"}""",
            """{"t": 13.0, "say": "run 2 · Junie finished in 13.0 s"}""",
            """{"t": 13.0, "say": "run 2 · not used: missing file"}"""))
        assertEquals(listOf("asked Junie for two one-line changes · 2 runs at once", "run 1 · bot_A.js: me.near ? 'shield' :",
            "run 1 · Junie finished in 12.0 s", "1 draft not used"), JunieSession.view(mixed).map { it.say })
    }

    @Test fun aReadyPairFoldsTheLogIntoOneWorkedForRow() {
        val rows = JunieSession.parse("""
            {"t":8.3,"say":"asked Junie for two one-line changes · 2 runs at once"}
            {"t":17.9,"say":"run 1 · bot_A.js: me.near ? 'attack' :"}
            {"t":36.5,"say":"run 1 · not used: choice does not matter (0.2 vs 0.4)"}
            {"t":42.6,"say":"run 2 · Junie finished in 36.7 s"}
            {"t":43.0,"say":"run 2 · 5 test fights: one wins 5/5, the other 0/5 ✓"}
            {"t":43.0,"say":"+ me.near && enemy.cooldown < 2 ? 'dodge' :"}
            {"t":43.0,"say":"+ me.near && me.cooldown < 1 ? 'shield' :"}
            {"t":43.0,"say":"ready · LIVE pair, written and tested in 37 s"}
        """.trimIndent().lines())
        val f = JunieSession.folded(rows)
        assertEquals("▸ Junie worked for 35 s · 2 runs · 1 not used · tested 5× each ✓", f[0].say)   // 43.0 − 8.3, as the lane counts
        assertEquals(listOf(true, true), f.drop(1).take(2).map { it.diff })
        assertEquals(true, f.last().ready)
        assertEquals(4, f.size)
        // r10b: given the lane's seconds, the row says the same number as the ticker ("written and tested in 37 s")
        assertEquals("▸ Junie worked for 37 s · 2 runs · 1 not used · tested 5× each ✓", JunieSession.folded(rows, 36.7)[0].say)
        // r10c ADV-03-8: a CACHED pair shows where it came from, not today's failed runs
        val cached = JunieSession.parse(listOf(
            """{"t": 1.0, "say": "asked Junie for two one-line changes · 2 runs at once"}""",
            """{"t": 46.0, "say": "run 1 · stopped at the 45-s limit"}""",
            """{"t": 46.0, "say": "run 2 · stopped at the 45-s limit"}""",
            """{"t": 47.0, "say": "+ me.near ? 'shield' :"}""",
            """{"t": 47.0, "say": "ready · a pair Junie wrote earlier, tested again on this champion"}"""))
        val fc = JunieSession.folded(cached, 45.0)
        assertEquals("▸ a pair Junie wrote earlier", fc[0].say)
        assertTrue(fc.none { it.say.contains("not used") || it.say.contains("worked for") })
        // still writing: the whole log, as before
        assertEquals(JunieSession.view(rows.take(4)), JunieSession.folded(rows.take(4)))
    }
}
