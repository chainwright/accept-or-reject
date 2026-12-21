package live.automateai.aor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Font
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import javax.swing.SwingUtilities

/** Film review r11 (WOW §8 item 1): the arena's fired label names whose line fired, "fired: line 6 · shield · ZOE".
 *  Starter lines are KAI; a long label gives up the action, never the name. */
class FiredLabelTest {
    private val zoeOn5 = mapOf(5 to "ZOE")   // ZOE's line is line 6 (index 5) of the champion

    @Test fun aFansLineFiredNamesTheFan() =
        assertEquals("fired: line 6 · shield · ZOE", FiredLabel.text("6:12", "shield", FiredLabel.author("6:12", zoeOn5)))

    @Test fun aStarterLineIsKai() =
        assertEquals("fired: line 3 · attack · KAI", FiredLabel.text("3:5", "attack", FiredLabel.author("3:5", zoeOn5)))

    @Test fun noLineOrNoLineageNoName() {
        assertNull(FiredLabel.author(null, zoeOn5))
        assertNull(FiredLabel.author("6:12", null))   // the habit tape's plain bot: no name rather than a guessed one
        assertEquals("fired: line – · idle", FiredLabel.text(null, "idle", null))
    }

    /** 1 char = 10 px: the action is cut with "…" until the label fits; the name stays whole */
    @Test fun aLongLabelCutsTheActionNotTheName() {
        val w = { s: String -> s.length * 10 }
        assertEquals("fired: line 12 · retreat · ZOE", FiredLabel.fit("12:3", "retreat", "ZOE", 300, w))
        assertEquals("fired: line 12 · retr… · ZOE", FiredLabel.fit("12:3", "retreat", "ZOE", 280, w))
        assertEquals("fired: line 12 · r… · ZOE", FiredLabel.fit("12:3", "retreat", "ZOE", 250, w))
        assertEquals("fired: line 12 · ZOE", FiredLabel.fit("12:3", "retreat", "ZOE", 200, w))
        assertEquals("line 12 · ZOE", FiredLabel.fit("12:3", "retreat", "ZOE", 130, w))
        assertEquals("ZOE", FiredLabel.fit("12:3", "retreat", "ZOE", 20, w))
        for (max in 0..400 step 10) assertTrue(FiredLabel.fit("12:3", "retreat", "ZOE", max, w).endsWith("ZOE"))
    }

    private fun panel(w: Int, a: Map<Int, String>?, b: Map<Int, String>?, shot: String? = null): ArenaPanel {
        ResultCardFitTest.family
        val p = ArenaPanel(); p.setSize(w, w * 520 / 1834)
        val tick = Tick(4.0, 120, "shield", 6.0, 110, "dodge", emptyList(), "6:12", "3:9")
        SwingUtilities.invokeAndWait { p.play(FightResult("champion", "time", 120, 110, List(30) { tick }), "MAY", "DEFENDED ×1", "VISITOR 7", "\"Dodge when it swings\"") {} }
        SwingUtilities.invokeAndWait { ArenaPanel::class.java.getDeclaredField("timer").apply { isAccessible = true }.get(p)?.let { (it as javax.swing.Timer).stop() } }
        ArenaPanel::class.java.getDeclaredField("i").apply { isAccessible = true }.setInt(p, 20)
        p.firedByA = a; p.firedByB = b
        val img = BufferedImage(p.width, p.height, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics(); p.paint(g); g.dispose()
        if (shot != null) (System.getenv("AOR_TEST_SHOTS")?.let(::File) ?: File("build/aor-test-shots").takeIf { it.isDirectory })?.let { d -> d.mkdirs(); ImageIO.write(img, "png", File(d, shot)) }
        return p
    }

    /** the frame the film cuts to in DAN's fight: ZOE's line fires for the champion; the visitor's own line on the right is YOU */
    @Test fun theArenaDrawsBothNamesAt1920() {
        val p = panel(1920, zoeOn5, mapOf(2 to "YOU"), shot = "fired_label_1920.png")
        assertEquals("fired: line 6 · shield · ZOE" to "fired: line 3 · dodge · YOU", p.lastFired)
    }

    @Test fun aStarterLineOnTheChallengerSideIsKai() =
        assertEquals("fired: line 3 · dodge · KAI", panel(1920, zoeOn5, emptyMap()).lastFired?.second)

    /** at 1920 no real label is cut: the longest action and a line in the tens fit the fighter's half at the 40-px font */
    @Test fun theLongestRealLabelFitsHalfOf1920() {
        ResultCardFitTest.family
        val g = BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB).createGraphics(); g.font = Booth.mono(Font.BOLD, 40f)
        val half = (1920 - 2 * 24) / 2 - 40 - 24
        val longest = FiredLabel.text("99:1", "forward", "ZOE")
        assertTrue("'$longest' is ${g.fontMetrics.stringWidth(longest)} px, half is $half", g.fontMetrics.stringWidth(longest) <= half)
    }

    /** a small window (the arena's scale stops at 0.5): the label is cut to fit and still ends on the name */
    @Test fun aNarrowArenaKeepsTheName() {
        val (a, b) = panel(700, zoeOn5, mapOf(2 to "YOU")).lastFired!!
        assertTrue(a, a.endsWith(" · ZOE") && a.length < "fired: line 6 · shield · ZOE".length)
        assertTrue(b, b.endsWith(" · YOU"))
    }
}
