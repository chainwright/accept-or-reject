package live.automateai.aor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** review r9 05_ready: "PRESS A OR B · NO CODING · PICK ONE" under the title while the pane said the LIVE pair was ready. The
 *  30-s idle timer had started an attract loop with a copy of the sub-line taken before the pair came in; the attract loop
 *  blanked the banner, so the "pair ready" update (bannerText == BEAT …) never matched. Now there is one ready screen. */
class ReadyCopyTest {
    private val live = "PRESS A OR B · AI AGENT JUNIE WROTE 2 CHANGES · ACCEPT ONE"

    @Test fun theSubLineFollowsThePair() {
        val a = ArenaPanel()
        a.setBanner("BEAT LEO", ReadyCopy.sub(null, online = true), keys = true)       // the replay ended before Junie did
        assertEquals("JUNIE IS WRITING YOUR TWO CHANGES…", a.subText)
        assertTrue(ReadyCopy.refresh(a, "BEAT LEO", "LIVE"))            // the pair comes in
        assertEquals("BEAT LEO", a.bannerText); assertEquals(live, a.subText)
        assertTrue(ReadyCopy.refresh(a, "BEAT LEO", "AUTO"))
        assertEquals("PRESS A OR B · ACCEPT ONE OF TWO TESTED CHANGES", a.subText)
    }

    @Test fun getReadyTurnsIntoTheTitleOnlyWithAPair() {
        val a = ArenaPanel()
        a.setBanner("GET READY", "Junie is writing the first pair…")
        assertFalse(ReadyCopy.refresh(a, "BEAT KAI", null)); assertEquals("GET READY", a.bannerText)
        assertTrue(ReadyCopy.refresh(a, "BEAT KAI", "CACHED")); assertEquals("BEAT KAI", a.bannerText); assertEquals(live, a.subText)
    }

    @Test fun aResultOnScreenIsLeftAlone() {
        val a = ArenaPanel()
        a.setBanner("NEW CHAMPION", "visitor 2 took the title with change B")
        assertFalse(ReadyCopy.refresh(a, "BEAT AMY", "LIVE")); assertEquals("visitor 2 took the title with change B", a.subText)
    }

    /** nothing is left that could freeze a copy of the sub-line: the attract loop is gone from the panel and the game */
    @Test fun noAttractLoop() {
        assertTrue(ArenaPanel::class.java.declaredMethods.none { it.name.contains("ttract") })
        val game = java.io.File("src/main/kotlin/live/automateai/aor/Game.kt").readText()
        assertFalse(game.contains("startAttract"))
        for (src in listOf(null, "LIVE", "CACHED", "AUTO")) assertFalse("$src: 'PICK ONE' promised", "PICK ONE" in ReadyCopy.sub(src))
    }

    /** live run 18.12 without a token: the ticker said "JUNIE · Junie is writing the next pair… 24 s" over a pane that said
     *  "Junie is offline at this booth (no token)". Offline, nothing on screen says Junie is writing. */
    @Test fun offlineNeverSaysJunieIsWriting() {
        assertFalse("writing" in ReadyCopy.sub(null, online = false).lowercase())
        assertFalse("is writing" in ReadyCopy.writing(false))
        assertEquals("Junie is writing the next pair…", ReadyCopy.writing(true))
        val game = java.io.File("src/main/kotlin/live/automateai/aor/Game.kt").readText()
        assertFalse("a hard-coded 'Junie is writing' outside ReadyCopy", Regex("junieNote.text = \"Junie is writing").containsMatchIn(game))
    }

    /** 21.12, an IDE with its network cut: the token was set, so the screen said "Junie is writing" while the lane used the reserve */
    @Test fun noNetworkInTheLaneTurnsTheScreenOffline() {
        val said = Regex("NO_NET = '([^']+)'").find(java.io.File("../arena/lane.js").readText())!!.groupValues[1]
        assertTrue(JunieSession.offline(listOf(JunieSession.Row(2.0, said))))
        assertFalse(JunieSession.offline(listOf(JunieSession.Row(2.0, "asked Junie for two one-line changes · 2 runs at once"))))
        assertFalse("writing" in ReadyCopy.first(false))
    }
}
