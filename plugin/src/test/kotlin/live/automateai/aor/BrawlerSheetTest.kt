package live.automateai.aor

import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** Draws every pose of both fighters into build/brawler_sheet.png (the Java2D port next to the fighter sketch sheet). */
class BrawlerSheetTest {
    @Test fun everyPoseDrawsInsideItsCell() {
        val poses = listOf("idle", "forward", "retreat", "attack", "shield", "dodge", "hit", "ko")
        val cw = 240; val chh = 300
        val img = BufferedImage(cw * poses.size, chh * 2, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = Color(0x1A1C22); g.fillRect(0, 0, img.width, img.height)
        for ((row, champ) in listOf(0 to true, 1 to false)) for ((i, pose) in poses.withIndex())
            Brawler.draw(g, pose, champ, "RAY", i * cw + cw / 2.0, row * chh + chh - 30.0, 0.8, mirror = !champ)
        g.dispose()
        val out = File("build/brawler_sheet.png").apply { parentFile.mkdirs() }
        ImageIO.write(img, "png", out)
        // something was drawn in every cell (not just the background)
        for (row in 0..1) for (i in poses.indices) {
            var lit = 0
            for (x in i * cw until (i + 1) * cw step 4) for (y in row * chh until (row + 1) * chh step 4) if (img.getRGB(x, y) != Color(0x1A1C22).rgb) lit++
            assertTrue("cell ${poses[i]} row $row is empty", lit > 200)
        }
    }
}
