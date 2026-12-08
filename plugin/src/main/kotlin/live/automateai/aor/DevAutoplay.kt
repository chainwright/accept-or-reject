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
        // -Daor.record=<dir>: the IDE paints its own top window into numbered JPEGs at 10 fps (ffmpeg makes the video)
        System.getProperty("aor.record")?.let { dir ->
            val out = File(dir).apply { mkdirs() }
            Thread {
                var n = 0
                while (true) {
                    val t0 = System.currentTimeMillis()
                    runCatching { SwingUtilities.invokeAndWait { snap(File(out, "f%05d.jpg".format(n++)), "jpg") } }
                    Thread.sleep(maxOf(1L, 100 - (System.currentTimeMillis() - t0)))
                }
            }.apply { isDaemon = true }.start()
        }
        // -Daor.locktest=true: the input lock (review r2 #3) against synthetic clicks and keys posted to the real event queue, no real mouse
        if (System.getProperty("aor.locktest") == "true") Thread {
            waitForGame(project); Thread.sleep(4000)
            fun windows() = Window.getWindows().count { it.isShowing }
            val before = windows()
            Window.getWindows().filter { it.isShowing }.forEach { w -> thisLogger().warn("AOR locktest: before ${w.javaClass.simpleName} ${w.width}x${w.height}") }
            SwingUtilities.invokeAndWait {
                val frame = com.intellij.openapi.wm.WindowManager.getInstance().getFrame(project) ?: return@invokeAndWait
                val q = java.awt.Toolkit.getDefaultToolkit().systemEventQueue
                val t = System.currentTimeMillis()
                // clicks at the project widget, the version-control widget, the tab close cross and the settings gear
                for ((x, y) in listOf(110 to 15, 220 to 15, 176 to 46, 1278 to 15).map { (x, y) -> x * frame.width / 1400 to y * frame.height / 787 }) {
                    val c = SwingUtilities.getDeepestComponentAt(frame, x, y) ?: frame
                    thisLogger().warn("AOR locktest: click ($x,$y) of ${frame.width}x${frame.height} -> ${c.javaClass.name} ${(c as? javax.swing.JComponent)?.toolTipText ?: ""}")
                    val p = SwingUtilities.convertPoint(frame, x, y, c)
                    for (id in listOf(java.awt.event.MouseEvent.MOUSE_PRESSED, java.awt.event.MouseEvent.MOUSE_RELEASED, java.awt.event.MouseEvent.MOUSE_CLICKED))
                        q.postEvent(java.awt.event.MouseEvent(c, id, t, java.awt.event.InputEvent.BUTTON1_DOWN_MASK, p.x, p.y, 1, false, java.awt.event.MouseEvent.BUTTON1))
                }
                // Double Shift (Search Everywhere) and Cmd+, (Settings)
                val f = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().focusOwner ?: frame
                for (i in 0 until 2) {
                    q.postEvent(java.awt.event.KeyEvent(f, java.awt.event.KeyEvent.KEY_PRESSED, t, java.awt.event.InputEvent.SHIFT_DOWN_MASK, java.awt.event.KeyEvent.VK_SHIFT, java.awt.event.KeyEvent.CHAR_UNDEFINED))
                    q.postEvent(java.awt.event.KeyEvent(f, java.awt.event.KeyEvent.KEY_RELEASED, t, 0, java.awt.event.KeyEvent.VK_SHIFT, java.awt.event.KeyEvent.CHAR_UNDEFINED))
                }
                for (i in 0 until 2) {   // double Ctrl (Run Anything)
                    q.postEvent(java.awt.event.KeyEvent(f, java.awt.event.KeyEvent.KEY_PRESSED, t, java.awt.event.InputEvent.CTRL_DOWN_MASK, java.awt.event.KeyEvent.VK_CONTROL, java.awt.event.KeyEvent.CHAR_UNDEFINED))
                    q.postEvent(java.awt.event.KeyEvent(f, java.awt.event.KeyEvent.KEY_RELEASED, t, 0, java.awt.event.KeyEvent.VK_CONTROL, java.awt.event.KeyEvent.CHAR_UNDEFINED))
                }
                q.postEvent(java.awt.event.KeyEvent(f, java.awt.event.KeyEvent.KEY_PRESSED, t, java.awt.event.InputEvent.META_DOWN_MASK, java.awt.event.KeyEvent.VK_COMMA, ','))
            }
            // a real balloon, as an IDE update offer or a plugin tip would raise
            com.intellij.notification.Notification("System Messages", "Update available", "IntelliJ IDEA 2026.3 is ready to install", com.intellij.notification.NotificationType.INFORMATION).notify(project)
            Thread.sleep(3000)
            val open = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project).openFiles.map { it.name }
            fun texts(c: java.awt.Container): List<String> = c.components.flatMap { ch -> listOfNotNull((ch as? javax.swing.JLabel)?.text, (ch as? AbstractButton)?.text) + (if (ch is java.awt.Container) texts(ch) else emptyList()) }
            Window.getWindows().filter { it.isShowing }.forEach { w -> thisLogger().warn("AOR locktest: window ${w.javaClass.simpleName} ${w.width}x${w.height} texts=${texts(w).filter { it.isNotBlank() }.take(8)}") }
            // booth keys must still get through: wait for a pair, Space starts the round, A picks
            val game = Game.of(project)
            for (i in 0 until 60) { if (game.nextButton.isEnabled) break; Thread.sleep(1000) }
            fun key(code: Int) = SwingUtilities.invokeAndWait {
                val f = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().focusOwner ?: com.intellij.openapi.wm.WindowManager.getInstance().getFrame(project)!!
                java.awt.Toolkit.getDefaultToolkit().systemEventQueue.postEvent(java.awt.event.KeyEvent(f, java.awt.event.KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, code, java.awt.event.KeyEvent.CHAR_UNDEFINED))
            }
            val ready = game.nextButton.isEnabled
            key(java.awt.event.KeyEvent.VK_SPACE); Thread.sleep(1500)
            val choiceShown = game.arena.choice != null
            key(java.awt.event.KeyEvent.VK_A); Thread.sleep(1500)
            thisLogger().warn("AOR locktest: keys ready=$ready space->choice=$choiceShown A->picked=${game.arena.choice == null || game.arena.choice?.picked == 1}")
            // staff chord: the booth must close and give the IDE back (tabs, tool windows, full screen off)
            if (System.getProperty("aor.exittest") == "true") {
                SwingUtilities.invokeAndWait {
                    val f = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().focusOwner ?: com.intellij.openapi.wm.WindowManager.getInstance().getFrame(project)!!
                    java.awt.Toolkit.getDefaultToolkit().systemEventQueue.postEvent(java.awt.event.KeyEvent(f, java.awt.event.KeyEvent.KEY_PRESSED, System.currentTimeMillis(),
                        java.awt.event.InputEvent.CTRL_DOWN_MASK or java.awt.event.InputEvent.ALT_DOWN_MASK or java.awt.event.InputEvent.SHIFT_DOWN_MASK, java.awt.event.KeyEvent.VK_Q, java.awt.event.KeyEvent.CHAR_UNDEFINED))
                }
                Thread.sleep(3000)
                val fr = com.intellij.openapi.wm.WindowManager.getInstance().getIdeFrame(project) as? com.intellij.openapi.wm.ex.IdeFrameEx
                val twm = com.intellij.openapi.wm.ToolWindowManager.getInstance(project)
                thisLogger().warn("AOR exittest: open=${com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project).openFiles.map { it.name }} fullscreen=${fr?.isInFullScreen} visibleToolWindows=${twm.toolWindowIds.filter { twm.getToolWindow(it)?.isVisible == true }}")
            }
            thisLogger().warn("AOR locktest: windows before=$before after=${windows()} popups=${Window.getWindows().filter { it.isShowing && it != com.intellij.openapi.wm.WindowManager.getInstance().getFrame(project) }.map { it.javaClass.simpleName + ":" + it.name }} open=$open")
        }.start()
        Thread {
            val game = waitForGame(project)
            var played = 0; var step = 0
            fun shot(tag: String) = shots?.let { d -> SwingUtilities.invokeAndWait { snap(File(d, "%02d_%s.png".format(step++, tag))) } }
            while (played < rounds) {
                while (!game.readyForNext) Thread.sleep(500)
                shot("ready")
                val pick = if (Math.random() < 0.5) "Accept A" else "Accept B"
                Thread {
                    Thread.sleep(3000)
                    shot("offer")
                    ApplicationManager.getApplication().invokeLater { game.pick(if (pick == "Accept A") 1 else 2) }
                }.start()
                ApplicationManager.getApplication().invokeLater { game.playRound() }   // IDE queue: write-safe, like a key press
                Thread.sleep(8000); shot("fight")
                played++
                thisLogger().warn("AOR autoplay: round $played clicked $pick")
            }
            Thread.sleep((System.getProperty("aor.endwait") ?: "25").toLong() * 1000); shot("end")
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

    private fun snap(f: File, format: String = "png") {
        // the top-most showing window: the round dialog when it is open, otherwise the IDE frame
        val shown = Window.getWindows().filter { it.isShowing && it.width > 300 }
        val w = shown.lastOrNull { it is java.awt.Dialog } ?: shown.lastOrNull { it is java.awt.Frame } ?: return
        val img = BufferedImage(w.width, w.height, if (format == "jpg") BufferedImage.TYPE_INT_RGB else BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics(); w.paint(g); g.dispose()
        ImageIO.write(img, format, f)
    }
}
