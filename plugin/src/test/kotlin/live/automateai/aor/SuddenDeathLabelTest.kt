package live.automateai.aor

import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import javax.swing.SwingUtilities

/** 09.12 autoplay: the sudden-death word was a 0.2-s pop that the next tick's word replaced. From the tick it starts, the clock
 *  box says SUDDEN DEATH (coral) instead of "OF 20 S", until the fight ends; before that tick it still says OF 20 S. */
class SuddenDeathLabelTest {
    private fun tick(n: Int) = Tick(4.0, 150, "shield", 6.0, 150, "shield", if (n == 50) listOf("suddendeath") else emptyList(), "5:shield", "5:shield")

    private fun frameAt(at: Int): BufferedImage {
        ResultCardFitTest.family
        val p = ArenaPanel(); p.setSize(1834, 520)
        SwingUtilities.invokeAndWait {
            p.play(FightResult("champion", "standoff", 150, 150, (0..80).map(::tick)), "IVY", "", "VISITOR 5", "") {}
        }
        for ((f, v) in listOf("i" to at)) ArenaPanel::class.java.getDeclaredField(f).apply { isAccessible = true }.setInt(p, v)
        SwingUtilities.invokeAndWait { ArenaPanel::class.java.getDeclaredField("timer").apply { isAccessible = true }.get(p)?.let { (it as javax.swing.Timer).stop() } }
        val img = BufferedImage(p.width, p.height, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics(); p.paint(g); g.dispose()
        (System.getenv("AOR_TEST_SHOTS")?.let(::File) ?: File("build/aor-test-shots").takeIf { it.isDirectory })?.let { d -> d.mkdirs(); ImageIO.write(img, "png", File(d, "sd_$at.png")) }
        return img
    }

    /** coral pixels in the clock box's bottom strip, where "OF 20 S" / "SUDDEN DEATH" is drawn */
    private fun coral(img: BufferedImage): Int {
        var n = 0; val cx = img.width / 2
        for (x in cx - 100 until cx + 100) for (y in 100 until 124) {
            val c = java.awt.Color(img.getRGB(x, y)); if (c.red > 200 && c.green in 70..140 && c.blue < 120) n++
        }
        return n
    }

    @Test fun clockSaysSuddenDeathFromItsTickOn() {
        val before = coral(frameAt(40)); val at = coral(frameAt(50)); val later = coral(frameAt(75))
        assertTrue("before sudden death the strip is not coral ($before)", before < 20)
        assertTrue("sudden death tick: coral label expected ($at)", at > 60)
        assertTrue("25 ticks later the label is still there ($later)", later > 60)
    }
}
