package live.automateai.aor

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Rectangle
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** The champion card (review r6 §14) at the booth's two widths: every text box inside the card, nothing under the QR,
 *  the corner card clear of the BEAT title. Arena sizes are the IDE frame's (1834×490 at 1920 wide) and the same at 1280. */
class ResultCardFitTest {
    private val long = ArenaPanel.ResultCard("VISITOR 12", "TOOK THE TITLE",
        "me.near && enemy.cooldown < 1 && me.dodgeCooldown < 1 && !enemy.guardBroken ? 'dodge' :",
        "Dodge when the nearby enemy is ready to attack and your dodge is ready, unless its guard is already broken.",
        "beat AMY2 · 118 – 0 · 14.3 s")
    private val defend = ArenaPanel.ResultCard("IVY", "DEFENDS ×3", "me.near && me.cooldown < 1 ? 'attack' :",
        "Attack up close when the attack is ready.", "beat VISITOR 7 · 96 – 0 · 9.8 s")

    private fun panel(w: Int, h: Int): ArenaPanel = ArenaPanel().apply {
        setSize(w, h)
        setHeader("IVY", "DEFENDED ×3 · TIRED −24 HP", "VISITOR 12", "")
        qrCaption = "VISITOR 12 · TAKE YOUR CARD"
        qr = Qr.of(Qr.card(12, "VISITOR 12", "A", long.sentence, long.line, "won", 0, 118, "AMY2"))
    }

    private fun age(p: ArenaPanel) = ArenaPanel::class.java.getDeclaredField("bannerAge").apply { isAccessible = true }.setInt(p, 200)

    private fun render(p: ArenaPanel, name: String): ArenaPanel.CardLayout {
        val img = BufferedImage(p.width, p.height, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics(); p.paint(g); g.dispose()
        System.getenv("AOR_TEST_SHOTS")?.let { d -> File(d).mkdirs(); ImageIO.write(img, "png", File(d, "$name.png")) }
        return p.lastCardLayout!!
    }

    private fun check(l: ArenaPanel.CardLayout, what: String) {
        val qr = l.qr; assertNotNull("$what: no QR", qr)
        assertTrue("$what: QR outside the island ${qr} ${l.island}", l.island.contains(qr!!))
        for ((t, r) in l.texts) {
            assertTrue("$what: '$t' $r outside the island ${l.island}", l.island.contains(r))
            assertTrue("$what: '$t' $r under the QR $qr", !r.intersects(qr))
            for ((t2, r2) in l.texts) if (r2 !== r) assertTrue("$what: '$t' $r overlaps '$t2' $r2", !r.intersects(r2))
            if (!t.endsWith("TAKE YOUR CARD")) assertTrue("$what: '$t' $r outside the card ${l.card}", l.card.contains(r))
        }
        assertTrue("$what: corner card ${l.card} over the title (right edge ${l.keepRightOf})", l.card.x >= l.keepRightOf)
        val shown = l.texts.map { it.first }
        assertTrue("$what: nothing drawn", shown.isNotEmpty())
    }

    @Test fun fitsAt1920And1280() {
        for ((w, h) in listOf(1834 to 490, 1222 to 327, 1920 to 430, 1280 to 300)) {
            for ((name, c) in listOf("new" to long, "defends" to defend)) {
                val p = panel(w, h)
                p.setBanner("NEW CHAMPION", "", Booth.CORAL); p.card = c; age(p)
                val l = render(p, "result_${w}_$name")
                check(l, "result $w×$h $name")
                // the 96-px tag, 30-px code and 27-px lines at full size when the room is there (1834 px wide IDE frame)
                assertTrue("$w $name: tag missing", l.texts.any { it.first == c.tag })
                assertTrue("$w $name: score missing", l.texts.any { it.first == c.tail })
                p.setBanner("BEAT IVY", "NO CODING · PICK ONE · PRESS A OR B", keys = true); p.cardToCorner(); age(p)
                check(render(p, "corner_${w}_$name"), "corner $w×$h $name")
                p.card = null
            }
        }
    }

    @Test fun cardLinesAreTheGivenOnes() {
        val p = panel(1834, 490); p.setBanner("IVY DEFENDS ×3"); p.card = defend; age(p)
        val l = render(p, "plain")
        for (s in listOf(defend.tag, defend.outcome, defend.line, defend.tail)) assertTrue("'$s' not drawn whole: ${l.texts.map { it.first }}", l.texts.any { it.first == s })
        assertTrue(l.texts.any { it.first == defend.sentence })
        assertTrue(Rectangle(l.island).contains(l.card))
    }
}
