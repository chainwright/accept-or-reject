package live.automateai.aor

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.diagnostic.thisLogger
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.ProjectActivity
import com.intellij.openapi.wm.ToolWindowManager
import java.awt.Window
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import javax.swing.AbstractButton
import javax.swing.SwingUtilities

/**
 * Development only. With -Daor.autoplay=N the game window opens by itself and plays N rounds with no one at the keyboard:
 * a "visitor" clicks Accept A or B after 3 s. With -Daor.shots=<dir> it saves a picture of every window at each step,
 * painted by the IDE itself (so other windows on the screen never get in the way). Does nothing at a real booth.
 */
class DevAutoplay : ProjectActivity {
    override suspend fun execute(project: Project) {
        val rounds = System.getProperty("aor.autoplay")?.toIntOrNull() ?: return
        val shots = System.getProperty("aor.shots")?.let { File(it).apply { mkdirs() } }
        ApplicationManager.getApplication().invokeLater {
            if (System.getProperty("aor.kiosk") == "true") Kiosk.open(project)
            else ToolWindowManager.getInstance(project).getToolWindow("Accept or Reject")?.show()
        }
        Thread {
            val game = waitForGame(project)
            var played = 0; var step = 0
            fun shot(tag: String) = shots?.let { d -> SwingUtilities.invokeAndWait { snap(File(d, "%02d_%s.png".format(step++, tag))) } }
            while (played < rounds) {
                while (!game.nextButton.isEnabled) Thread.sleep(500)
                shot("ready")
                val pick = if (Math.random() < 0.5) "Accept A" else "Accept B"
                Thread {
                    Thread.sleep(3000)
                    shot("offer")
                    SwingUtilities.invokeLater { findButton(pick)?.doClick() }
                }.start()
                SwingUtilities.invokeLater { game.nextButton.doClick() }
                Thread.sleep(8000); shot("fight")
                played++
                thisLogger().warn("AOR autoplay: round $played clicked $pick")
            }
            Thread.sleep(25000); shot("end")
            thisLogger().warn("AOR autoplay: done $played rounds")
        }.start()
    }

    private fun waitForGame(project: Project): Game {
        while (true) {
            val g = Game.of(project)
            if (g.root.isShowing) return g
            Thread.sleep(500)
        }
    }

    private fun findButton(label: String): AbstractButton? = Window.getWindows().filter { it.isShowing }.firstNotNullOfOrNull { find(it, label) }

    private fun find(c: java.awt.Container, label: String): AbstractButton? {
        for (ch in c.components) {
            if (ch is AbstractButton && ch.text == label && ch.isShowing) return ch
            if (ch is java.awt.Container) find(ch, label)?.let { return it }
        }
        return null
    }

    private fun snap(f: File) {
        // the top-most showing window: the round dialog when it is open, otherwise the IDE frame
        val shown = Window.getWindows().filter { it.isShowing && it.width > 300 }
        val w = shown.lastOrNull { it is java.awt.Dialog } ?: shown.lastOrNull { it is java.awt.Frame } ?: return
        val img = BufferedImage(w.width, w.height, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics(); w.paint(g); g.dispose()
        ImageIO.write(img, "png", f)
    }
}
