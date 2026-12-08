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
    private var ideMode: IdeBooth? = null

    /** -Daor.frame=ide: the booth runs in the real IntelliJ main window (review r2 #1, behind a toggle); default is the kiosk window. */
    fun open(project: Project) {
        if (System.getProperty("aor.frame") == "ide") { if (ideMode == null) ideMode = IdeBooth(project).also { it.open() }; return }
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
        ideMode?.let { ideMode = null; it.close(); return }
        val f = frame ?: return
        frame = null
        f.contentPane = javax.swing.JPanel()
        f.dispose()
    }

    private fun anyDialogOpen() = java.awt.Window.getWindows().any { it is java.awt.Dialog && it.isShowing }
}

/**
 * Booth in the real IDE frame: the arena opens as an editor tab, tool windows are hidden, the frame goes full screen,
 * and an input lock at the event-queue level makes all real chrome look-only (review r2 #3: "ships with #1 or #1 doesn't ship").
 * Only A, B, Space and the staff chord Ctrl+Alt+Shift+Q get through; letters, Enter and Backspace too while a champion types initials.
 */
private class IdeBooth(private val project: Project) {
    private val lock = com.intellij.openapi.util.Disposer.newDisposable("aor-booth-lock")
    private val file = ArenaFile(project)
    private var hidden = emptyList<String>()
    private var openBefore = emptyList<com.intellij.openapi.vfs.VirtualFile>()
    private var balloonsBefore: Boolean? = null
    private val doubleKeys = listOf("SearchEverywhere", "RunAnything", "GotoAction")

    fun open() {
        val game = Game.of(project)
        if (game.root.componentCount == 0) game.start()
        val fem = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project)
        openBefore = fem.openFiles.toList()
        fem.openFile(file, true)
        openBefore.forEach { fem.closeFile(it) }
        val twm = com.intellij.openapi.wm.ToolWindowManager.getInstance(project)
        hidden = twm.toolWindowIds.filter { twm.getToolWindow(it)?.isVisible == true }
        hidden.forEach { twm.getToolWindow(it)?.hide() }
        (com.intellij.openapi.wm.WindowManager.getInstance().getIdeFrame(project) as? com.intellij.openapi.wm.ex.IdeFrameEx)?.toggleFullScreen(true)
        if (System.getProperty("aor.nolock") != "true")   // nolock: dev control run for the lock test only
            com.intellij.ide.IdeEventQueue.getInstance().addDispatcher(com.intellij.ide.IdeEventQueue.EventDispatcher { e -> filter(e, game) }, lock)
        // double Shift / double Ctrl are caught by the IDE's own handler before any plugin dispatcher (08.12 lock test): switch them off for the booth
        // no balloons over the booth (update offers, indexing, plugin tips): the IDE's own "do not disturb"; restored on exit
        if (System.getProperty("aor.nolock") != "true") com.intellij.notification.impl.NotificationsConfigurationImpl.getInstanceImpl().let { balloonsBefore = it.SHOW_BALLOONS; it.SHOW_BALLOONS = false }
        if (System.getProperty("aor.nolock") != "true") doubleKeys.forEach { com.intellij.openapi.keymap.impl.ModifierKeyDoubleClickHandler.getInstance().suppressAction(it) }
    }

    private fun filter(e: java.awt.AWTEvent, game: Game): Boolean {
        if (e is java.awt.event.KeyEvent) {
            val staff = KeyEvent.CTRL_DOWN_MASK or KeyEvent.ALT_DOWN_MASK or KeyEvent.SHIFT_DOWN_MASK
            if (e.keyCode == KeyEvent.VK_Q && (e.modifiersEx and staff) == staff) { if (e.id == KeyEvent.KEY_PRESSED) Kiosk.close(); return true }
            if (InitialsDialog.showing && (e.keyCode in KeyEvent.VK_A..KeyEvent.VK_Z || e.keyCode == KeyEvent.VK_ENTER || e.keyCode == KeyEvent.VK_BACK_SPACE || e.id == KeyEvent.KEY_TYPED)) return false
            if (e.id == KeyEvent.KEY_PRESSED && e.modifiersEx == 0) game.press(e.keyCode)
            return true
        }
        return e is java.awt.event.MouseEvent   // clicks, wheel, drags, hover: none reach the IDE
    }

    fun close() {
        com.intellij.openapi.util.Disposer.dispose(lock)
        balloonsBefore?.let { com.intellij.notification.impl.NotificationsConfigurationImpl.getInstanceImpl().SHOW_BALLOONS = it }
        doubleKeys.forEach { com.intellij.openapi.keymap.impl.ModifierKeyDoubleClickHandler.getInstance().unsuppressAction(it) }
        (com.intellij.openapi.wm.WindowManager.getInstance().getIdeFrame(project) as? com.intellij.openapi.wm.ex.IdeFrameEx)?.toggleFullScreen(false)
        val fem = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project)
        openBefore.forEach { fem.openFile(it, false) }
        fem.closeFile(file)
        val twm = com.intellij.openapi.wm.ToolWindowManager.getInstance(project)
        hidden.forEach { twm.getToolWindow(it)?.show() }
    }
}

class KioskAction : AnAction("Accept or Reject: Booth Mode") {
    override fun actionPerformed(e: AnActionEvent) { e.project?.let { Kiosk.open(it) } }
}
