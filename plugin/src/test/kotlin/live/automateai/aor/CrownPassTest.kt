package live.automateai.aor

import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import javax.swing.SwingUtilities

/** r10c 03 ADV-03-5: on a title by KO the crown leaves the fallen champion and lands on the challenger's head over the KO hold. */
class CrownPassTest {
    private fun tick(n: Int) = Tick(4.0, if (n >= 40) 0 else 150 - n * 3, "attack", 6.0, 100, "attack", emptyList(), "5:attack", "5:attack")

    private fun frame(rollMs: Long, onPoints: Boolean = false): BufferedImage {
        ResultCardFitTest.family
        val p = ArenaPanel(); p.setSize(1834, 520)
        SwingUtilities.invokeAndWait { p.play(FightResult("challenger", if (onPoints) "time" else "ko", if (onPoints) 40 else 0, 100,
            (0..40).map { if (onPoints) tick(it).copy(ahp = 40) else tick(it) }), "KAI", "", "KIM", "") {} }
        SwingUtilities.invokeAndWait { ArenaPanel::class.java.getDeclaredField("timer").apply { isAccessible = true }.get(p)?.let { (it as javax.swing.Timer).stop() } }
        ArenaPanel::class.java.getDeclaredField("i").apply { isAccessible = true }.setInt(p, 40)
        ArenaPanel::class.java.getDeclaredField(if (onPoints) "passAt" else "koAt").apply { isAccessible = true }.setLong(p, System.currentTimeMillis() - rollMs)
        val img = BufferedImage(p.width, p.height, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics(); p.paint(g); g.dispose()
        (System.getenv("AOR_TEST_SHOTS")?.let(::File) ?: File("build/aor-test-shots").takeIf { it.isDirectory })?.let { d -> d.mkdirs(); ImageIO.write(img, "png", File(d, "crown_${if (onPoints) "pts_" else ""}$rollMs.png")) }
        return img
    }

    /** gold crown pixels (#F5C451 family) in the right half, above the floor band */
    private fun goldRight(img: BufferedImage): Int {
        var n = 0
        for (x in img.width / 2 until img.width) for (y in 0 until img.height * 3 / 4) {
            val c = img.getRGB(x, y); val r = c shr 16 and 0xFF; val gg = c shr 8 and 0xFF; val b = c and 0xFF
            if (r > 220 && gg in 170..215 && b in 50..110) n++
        }
        return n
    }

    @Test fun theCrownEndsOnTheChallenger() {
        val start = goldRight(frame(0)); val end = goldRight(frame(890))
        assertTrue("crown on the challenger's side at the end of the KO hold ($start → $end)", end > start + 150)
    }

    /** 19.12: a title on points (no KO) left the crown on the standing champion; now it lifts off and lands on the challenger too */
    @Test fun onPointsTheCrownAlsoEndsOnTheChallenger() {
        val start = goldRight(frame(0, onPoints = true)); val end = goldRight(frame(890, onPoints = true))
        assertTrue("crown on the challenger's side at the end of the points beat ($start → $end)", end > start + 150)
    }
}
