package live.automateai.aor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Font
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** The split result screen (review r7 change 1): champion card left, the visitor's own "YOUR PICK" card with their QR right,
 *  at the booth's two widths. Every text box inside its own card, nothing under the QR, no overlaps, the QR at a whole number
 *  of px per module (6 at 1920), and the 2-m fields (line, sentence, score, caption, WINNER) at ≥ 27 px cap at 1920.
 *  Arena widths are the IDE frame's (1834 at 1920 wide, 1222 at 1280); the result height is the one Game gives the arena. */
class ResultCardFitTest {
    companion object {
        /** The IDE bundles JetBrains Mono; the test JVM may not have it installed. Register the JBR's copy so widths and caps
         *  are the booth's, not a fallback font's. */
        val family: String = run {
            val ge = GraphicsEnvironment.getLocalGraphicsEnvironment()
            if ("JetBrains Mono" !in ge.availableFontFamilyNames) {
                val roots = listOfNotNull(System.getProperty("java.home")?.let { File(it, "lib/fonts") }) +
                    (File(System.getProperty("user.home"), ".gradle/caches").listFiles().orEmpty().map { File(it, "transforms") }
                        .flatMap { it.listFiles().orEmpty().toList() }.map { File(it, "transformed/extracted/jbr/Contents/Home/lib/fonts") })
                roots.firstOrNull { File(it, "JetBrainsMono-Bold.ttf").exists() }?.let { d ->
                    for (n in listOf("JetBrainsMono-Regular.ttf", "JetBrainsMono-Bold.ttf")) File(d, n).takeIf { it.exists() }?.let { ge.registerFont(Font.createFont(Font.TRUETYPE_FONT, it)) }
                }
            }
            Booth.mono(Font.BOLD, 40f).family.also { println("ResultCardFitTest font: $it") }
        }
    }

    private val longWin = Outcome(12, "AMY2", "A", "Dodge when the nearby enemy is ready to attack and your dodge is ready, unless its guard is already broken.",
        "    me.near && enemy.cooldown < 1 && me.dodgeCooldown < 1 && !enemy.guardBroken ? 'dodge' : // Dodge when …", "won", 0, 118, "IVY", 0, 0, "14.3",
        replaced = "    me.near && enemy.cooldown < 1 ? 'attack' : // Hit when close")
    private val lost = Outcome(7, "MAY", "B", "Raise shield when close and the enemy cannot dodge.", "me.near && enemy.dodgeCooldown > 0 ? 'shield' :", "lost", 96, 0, "IVY", 3, 24, "9.8",
        "    me.near && me.cooldown < 1 ? 'attack' : // Attack up close when the attack is ready.", "Attack up close when the attack is ready.")
    private val standoff = Outcome(9, "DOT", "A", "Press forward into the ready foe.", "enemy.cooldown < 1 ? 'forward' :", "standoff", 150, 150, "LEO", 2, 16, "5.1",
        "    me.near ? 'attack' :", "")
    /** review r9 13_result: both at 0 hp, the champion keeps the title on the tie (RUN.txt visitor 3) */
    private val doubleKo = Outcome(3, "DOT", "B", "Attack when near and the enemy has low health.", "me.near && enemy.hp < 41 ? 'attack' :", "lost", 0, 0, "AMY", 1, 8, "7.4",
        "    me.near && me.cooldown < 1 ? 'attack' : // Attack when near and your attack is ready.", "Attack when near and your attack is ready.")
    /** r10b ADV-03-1: a loss with the lesson row (the longest wording: two conditions) */
    private val lostLesson = Outcome(7, "MAY", "B", "Raise shield when close and the enemy cannot dodge.", "me.near && enemy.dodgeCooldown > 0 ? 'shield' :", "lost", 96, 0, "IVY", 3, 24, "9.8",
        "    me.near && me.cooldown < 1 ? 'attack' : // Attack up close when the attack is ready.", "Attack up close when the attack is ready.").apply {
        lesson = HabitCopy.lesson("IVY", 1.0, "YOU'RE HURT & {who} IS ABOUT TO HIT|BACK OFF", null)!! }
    private val all = listOf("won" to longWin, "lost" to lost, "standoff" to standoff, "doubleko" to doubleKo, "lostlesson" to lostLesson)

    private fun panel(w: Int, h: Int, o: Outcome): ArenaPanel = ArenaPanel().apply {
        family
        setSize(w, h)
        setHeader(o.rival, "DEFENDED ×3 · TIRED −24 HP", o.tag, "")
        setResult(o.headerSubs().first, o.headerSubs().second, o.winnerSide)
        qrCaption = o.caption(); qr = Qr.of(o.cardUrl())
        setBanner("RESULT", "", Booth.CORAL); card = o.championCard(); pick = o.pickCard()
    }

    private fun age(p: ArenaPanel) = ArenaPanel::class.java.getDeclaredField("bannerAge").apply { isAccessible = true }.setInt(p, 200)

    private fun render(p: ArenaPanel, name: String): ArenaPanel.CardLayout {
        val img = BufferedImage(p.width, p.height, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics(); p.paint(g); g.dispose()
        // frames for a human look: AOR_TEST_SHOTS=<dir>, or an existing build/aor-test-shots (the platform test task drops the env)
        (System.getenv("AOR_TEST_SHOTS")?.let(::File) ?: File("build/aor-test-shots").takeIf { it.isDirectory })?.let { d -> d.mkdirs(); ImageIO.write(img, "png", File(d, "$name.png")) }
        return p.lastCardLayout!!
    }

    private fun checkResult(l: ArenaPanel.CardLayout, what: String) {
        val qr = l.qr; assertNotNull("$what: no QR", qr)
        val pick = l.pickCard; assertNotNull("$what: no YOUR PICK card", pick)
        assertTrue("$what: QR $qr outside the YOUR PICK card $pick", pick!!.contains(qr!!))
        assertTrue("$what: the two cards overlap ${l.card} $pick", !l.card.intersects(pick))
        assertTrue("$what: QR ${qr.width} px is not a whole ${l.qrModule} px per module", l.qrModule >= 1 && qr.width == (l.qrModules + 2 * ArenaPanel.QZ) * l.qrModule)
        val champTexts = l.texts.filter { t -> l.pickTexts.none { it.second === t.second } }
        for ((t, r) in champTexts) assertTrue("$what: '$t' $r outside the champion card ${l.card}", l.card.contains(r))
        for ((t, r) in l.pickTexts) assertTrue("$what: '$t' $r outside the YOUR PICK card $pick", pick.contains(r))
        for ((t, r) in l.texts) {
            assertTrue("$what: '$t' $r under the QR $qr", !r.intersects(qr))
            for ((t2, r2) in l.texts) if (r2 !== r) assertTrue("$what: '$t' $r overlaps '$t2' $r2", !r.intersects(r2))
        }
    }

    @Test fun splitFitsAt1920And1280() {
        for (w in listOf(1834, 1222)) for ((name, o) in all) {
            val h = ArenaPanel.resultHeight(w, maxOf(Qr.of(o.cardUrl())!!.width, 49))   // as Game.tallArena sizes it
            val p = panel(w, h, o); age(p)
            val l = render(p, "split_${w}_$name")
            checkResult(l, "split $w×$h $name")
            val shown = l.texts.map { it.first }
            val c = o.championCard(); val pc = o.pickCard()
            for (s in listOf(c.tag, c.outcome, c.tail, pc.tag, pc.verdict, o.caption())) assertTrue("$w $name: '$s' not drawn whole: $shown", s in shown)
            if (w == 1834) {
                assertTrue("$name: QR ${l.qrModule} px/module < 6 at 1920", l.qrModule >= 6)
                for (f in listOf("line", "sentence", "score", "caption")) l.caps[f]?.let { assertTrue("$name: $f cap ${it} px < 27 at 1920 (${l.caps})", it >= 27) }
                for (f in listOf("line", "score", "caption")) assertTrue("$name: $f not drawn (${l.caps})", f in l.caps)
                val win = p.lastWinner; assertNotNull("$name: no WINNER line", win)
                assertTrue("$name: '${win!!.first}' cap ${win.second} px < 27 at 1920", win.second >= 27)
                // the header's winner line is drawn whole, never cut by the fight clock (r10: "DOUBLE KO · KEEPS THE TIT…")
                assertEquals("$name: header winner line cut", if (o.winnerSide == 1) o.headerSubs().first else o.headerSubs().second, win.first)
                println("split $w×$h $name: QR ${l.qr!!.width} px, ${l.qrModule} px/module, caps ${l.caps}, header '${win.first}' ${win.second} px")
            }
        }
    }

    /** At the old arena heights (no taller split yet, or a small screen) everything still fits; only the QR gets fewer px per module. */
    @Test fun stillFitsWhenTheArenaIsShort() {
        for ((w, h) in listOf(1834 to 490, 1222 to 327, 1920 to 430, 1280 to 300)) for ((name, o) in all) {
            val p = panel(w, h, o); age(p)
            checkResult(render(p, "short_${w}_$name"), "short $w×$h $name")
        }
    }

    @Test fun cornerCardIsTheVisitorsAndClearOfTheTitle() {
        // the ready screen keeps the tall arena while the QR is up (Game.tallArena); the short sizes are the fallback
        for ((w, h) in listOf(1834 to ArenaPanel.resultHeight(1834), 1222 to ArenaPanel.resultHeight(1222), 1834 to 490, 1222 to 327, 1280 to 300)) for ((name, o) in all) {
            val p = panel(w, h, o)
            p.setBanner("BEAT ${o.holder}", "PRESS A OR B · AI AGENT JUNIE WROTE 2 CHANGES · ACCEPT ONE", keys = true); p.cardToCorner(); age(p)
            val l = render(p, "corner_${w}_$name")
            val qr = l.qr; assertNotNull(qr)
            assertTrue("corner $w $name: QR not whole px per module", qr!!.width == (l.qrModules + 2 * ArenaPanel.QZ) * l.qrModule)
            for ((t, r) in l.texts) {
                assertTrue("corner $w $name: '$t' $r outside the island", l.island.contains(r))
                assertTrue("corner $w $name: '$t' $r under the QR", !r.intersects(qr))
                if (t != "TAKE YOUR CARD") assertTrue("corner $w $name: '$t' $r outside the corner card ${l.card}", l.card.contains(r))
            }
            assertTrue("corner $w $name: over the title", l.card.x >= l.keepRightOf)
            assertTrue("corner $w $name: the corner must show the visitor's tag ${o.tag}: ${l.texts.map { it.first }}", l.texts.any { o.tag in it.first })
            println("corner $w×$h $name: QR ${qr.width} px, ${l.qrModule} px/module")
        }
    }

    /** One record, one truth (review r7: "HOLDS · NEW TITLE", "0 DEFENDED" next to "DEFENDS ×1"; the QR opened another card). */
    @Test fun everyLineComesFromTheSameOutcome() {
        for ((name, o) in all) {
            val (champSub, challSub) = o.headerSubs()
            val url = o.cardUrl()
            assertTrue("$name: QR names ${o.tag}: $url", url.contains("n=${o.tag}&"))
            assertTrue("$name: QR outcome: $url", url.contains("o=${o.kind}&"))
            assertEquals(o.tag, o.pickCard().tag)
            assertTrue(o.caption().startsWith("${o.tag} · "))
            assertTrue("$name: '$champSub' / '${o.readyLine()}' say NEW TITLE on a hold", o.won || ("NEW TITLE" !in champSub && "NEW TITLE" !in o.readyLine()))
            when (o.kind) {
                "won" -> { assertEquals("WINNER", challSub); assertEquals(o.tag, o.championCard().tag); assertEquals("NEW TITLE", o.readyLine()); assertEquals(o.tag, o.holder) }
                "lost" -> { assertTrue(champSub.endsWith(o.championCard().outcome)); assertTrue(o.readyLine().startsWith("DEFENDED ×${o.reign}")); assertTrue(o.championCard().tail.contains(o.tag)) }
                "standoff" -> { assertTrue(champSub.startsWith(o.championCard().outcome)); assertTrue(champSub.endsWith("DEFENDED ×${o.reign}")); assertEquals("STANDOFF", o.pickCard().verdict) }
            }
        }
    }

    @Test fun tagsAreCleaned() {
        assertEquals("MAY", Tags.clean("may", 3)); assertEquals("V3", Tags.clean("ass", 3)); assertEquals("V4", Tags.clean("", 4))
    }

    /** r10b ADV-03-4: the title plate over the champion card, settled (1 s in): headline and both lines inside the card, clear of
     *  the QR, at both booth widths; the insert and the replaced case. */
    @Test fun titlePlateFitsTheChampionCard() {
        for (w in listOf(1834, 1222)) for ((name, pl) in listOf(
            "insert" to ArenaPanel.TitlePlate("AMY2'S LINE NOW RUNS FIRST", "me.near && enemy.cooldown < 1 && me.dodgeCooldown < 1 ? 'dodge' :", "AMY2",
                "me.near && enemy.cooldown < 1 ? 'attack' :", "then IVY's", false, System.currentTimeMillis() - 1000),
            "replace" to ArenaPanel.TitlePlate("AMY2'S LINE TOOK LEO'S PLACE", "me.near ? 'dodge' :", "AMY2", "LEO · held 4 min", "OUT", true, System.currentTimeMillis() - 1000))) {
            val p = panel(w, if (w > 1300) 430 else 360, longWin); age(p); p.plate = pl
            val l = render(p, "plate_${w}_$name")
            assertEquals("$name $w: the plate was drawn", 1, l.caps["plate"])
            checkResult(l, "plate $name $w")
            assertTrue("$name $w: headline at ≥ 27 px cap", (l.caps["plate.head"] ?: 0) >= if (w > 1300) 27 else 18)
            p.plate = null
        }
    }
}
