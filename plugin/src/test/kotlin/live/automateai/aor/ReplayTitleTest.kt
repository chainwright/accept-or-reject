package live.automateai.aor

import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import javax.swing.SwingUtilities

/** 21.12: on the 2× replay the event word (BLOCKED −3) sat on the last letter of the name in "REPLAY · 2× · KAI vs SAM". */
class ReplayTitleTest {
    private fun field(n: String) = ArenaPanel::class.java.getDeclaredField(n).apply { isAccessible = true }

    @Test fun theEventWordKeepsClearOfTheReplayTitle() {
        ResultCardFitTest.family
        val ticks = (0..40).map { Tick(4.0, 100, "attack", 6.0, 100, "shield", emptyList(), "5:attack", "5:shield") }
        for ((w, h) in listOf(1920 to 514, 1834 to 520, 1222 to 327)) for (word in listOf("BLOCKED −3", "COUNTER −20", "SUDDEN DEATH · NO BLOCKING")) for (age in listOf(0, 8)) {
            val p = ArenaPanel(); p.setSize(w, h)
            SwingUtilities.invokeAndWait { p.replayEnd(FightResult("challenger", "ko", 0, 100, ticks), "REPLAY · 2× · KAI vs SAM") {}
                (field("replay").get(p) as javax.swing.Timer).stop() }
            field("i").setInt(p, 20); field("popTick").setInt(p, 20); field("popFrames").setInt(p, age); field("pop").set(p, word to Color(0xFF6B5E))
            val img = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB); val g = img.createGraphics(); p.paint(g); g.dispose()
            File("build/aor-test-shots").takeIf { it.isDirectory }?.let { if (word.startsWith("BLOCKED")) ImageIO.write(img, "png", File(it, "replay_${w}_$age.png")) }
            val (title, left, right) = p.lastPop!!
            assertTrue("$word covers the title at $w, age $age: title ends $title, word starts $left", left > title)
            assertTrue("$word leaves the screen at $w, age $age: $right", right < w)
        }
    }
}
