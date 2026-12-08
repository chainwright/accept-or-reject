package live.automateai.aor

import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.project.Project
import java.awt.GraphicsEnvironment
import java.awt.event.KeyEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import javax.swing.JComponent
import javax.swing.JFrame
import javax.swing.KeyStroke
import javax.swing.WindowConstants

/**
 * Booth mode: the game fills the screen and the rest of the IDE is out of reach.
 * The window has no title bar and cannot be closed by a visitor; staff leave with Ctrl+Alt+Shift+Q.
 */
object Kiosk {
    private var frame: JFrame? = null

    fun open(project: Project) {
        if (frame != null) return
        val game = Game.of(project)
        if (game.root.componentCount == 0) game.start()
        val f = JFrame("Accept or Reject").apply {
            isUndecorated = true
            defaultCloseOperation = WindowConstants.DO_NOTHING_ON_CLOSE
            contentPane = game.root
            addWindowListener(object : WindowAdapter() {
                // if a visitor manages to switch away, bring the game back
                override fun windowDeactivated(e: WindowEvent) { if (frame != null && !anyDialogOpen()) toFront() }
            })
        }
        game.root.registerKeyboardAction({ close() },
            KeyStroke.getKeyStroke(KeyEvent.VK_Q, KeyEvent.CTRL_DOWN_MASK or KeyEvent.ALT_DOWN_MASK or KeyEvent.SHIFT_DOWN_MASK),
            JComponent.WHEN_IN_FOCUSED_WINDOW)
        val screen = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice
        f.bounds = screen.defaultConfiguration.bounds
        f.isVisible = true
        frame = f
    }

    fun close() {
        val f = frame ?: return
        frame = null
        f.contentPane = javax.swing.JPanel()
        f.dispose()
    }

    private fun anyDialogOpen() = java.awt.Window.getWindows().any { it is java.awt.Dialog && it.isShowing }
}

class KioskAction : AnAction("Accept or Reject: Booth Mode") {
    override fun actionPerformed(e: AnActionEvent) { e.project?.let { Kiosk.open(it) } }
}
