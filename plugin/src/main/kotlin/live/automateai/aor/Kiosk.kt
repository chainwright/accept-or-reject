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

    /** The booth runs in the real IntelliJ main window; -Daor.frame=window gives the older separate window. */
    val inIde: Boolean get() = System.getProperty("aor.frame") != "window"

    /** [locked]: a real booth, where only the game's keys work. Unlocked, the IDE stays usable and the game listens for its keys. */
    fun open(project: Project, locked: Boolean = true) {
        if (inIde) {
            if (ideMode?.locked == false && locked) close()
            if (ideMode == null) ideMode = IdeBooth(project, locked && System.getProperty("aor.nolock") != "true").also { it.open() }
            return
        }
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
private class IdeBooth(private val project: Project, val locked: Boolean) {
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
        installFirst(com.intellij.ide.IdeEventQueue.EventDispatcher { e -> if (locked) filter(e, game) else gameKey(e, game) })
        // double Shift / double Ctrl are caught by the IDE's own handler before any plugin dispatcher (08.12 lock test): switch them off for the booth
        // no balloons over the booth (update offers, indexing, plugin tips): the IDE's own "do not disturb"; restored on exit
        com.intellij.notification.impl.NotificationsConfigurationImpl.getInstanceImpl().let { balloonsBefore = it.SHOW_BALLOONS; it.SHOW_BALLOONS = false }
        if (locked) { closePopups(); heal.start() }
        if (locked) doubleKeys.forEach { com.intellij.openapi.keymap.impl.ModifierKeyDoubleClickHandler.getInstance().suppressAction(it) }
        if (locked) hideChrome()
    }

    /**
     * Bench H (08.12 monkey, 12,922 events): "Version Control" floated after a click on a tool-window stripe button and
     * "Notifications" floated from the status bar, each for up to a second until healOnce hid it. In the booth there is no
     * chrome to click: stripes and the status bar are hidden (restored on exit), and any tool window that shows is hidden
     * at once from the ToolWindowManager event, not on the next heal tick.
     */
    private var stripesBefore: Boolean? = null
    private var statusBefore: Boolean? = null
    private fun hideChrome() {
        val ui = com.intellij.ide.ui.UISettings.getInstance()
        stripesBefore = ui.hideToolStripes; statusBefore = ui.showStatusBar
        ui.hideToolStripes = true; ui.showStatusBar = false; ui.fireUISettingsChanged()
        project.messageBus.connect(lock).subscribe(com.intellij.openapi.wm.ex.ToolWindowManagerListener.TOPIC,
            object : com.intellij.openapi.wm.ex.ToolWindowManagerListener {
                override fun toolWindowShown(toolWindow: com.intellij.openapi.wm.ToolWindow) {
                    com.intellij.openapi.application.ApplicationManager.getApplication().invokeLater {
                        if (!project.isDisposed && toolWindow.isVisible) { toolWindow.hide(); healed++ }
                    }
                }
            })
    }
    private fun restoreChrome() {
        val ui = com.intellij.ide.ui.UISettings.getInstance()
        stripesBefore?.let { ui.hideToolStripes = it }; statusBefore?.let { ui.showStatusBar = it }
        if (stripesBefore != null || statusBefore != null) ui.fireUISettingsChanged()
    }

    /**
     * The lock must run before the IDE's own dispatchers: addDispatcher appends to the end of the list, and the glass pane and
     * keymap dispatchers registered earlier still saw stripe-button drags and Cmd+Shift+A (08.12 monkey test: Git tool window
     * floated, Find Action opened). Booth-only: insert at index 0 by reflection; fall back to addDispatcher if the field moves.
     */
    private fun installFirst(d: com.intellij.ide.IdeEventQueue.EventDispatcher) {
        val q = com.intellij.ide.IdeEventQueue.getInstance()
        val list = runCatching {
            val f = com.intellij.ide.IdeEventQueue::class.java.getDeclaredField("dispatchers"); f.isAccessible = true
            @Suppress("UNCHECKED_CAST") (f.get(q) as MutableList<com.intellij.ide.IdeEventQueue.EventDispatcher>)
        }.getOrNull()
        if (list != null) {
            list.add(0, d)
            com.intellij.openapi.util.Disposer.register(lock) { list.remove(d) }
            com.intellij.openapi.diagnostic.Logger.getInstance(Kiosk::class.java).warn("AOR lock: first of ${list.size} dispatchers")
        } else {
            q.addDispatcher(d, lock)
            com.intellij.openapi.diagnostic.Logger.getInstance(Kiosk::class.java).warn("AOR lock: reflection failed, appended")
        }
    }

    /**
     * Second line of defence: the IDE hands events to an open popup before any dispatcher (IdePopupManager), so a 12-min monkey
     * test still floated tool windows and opened Find Action (08.12). Every second the booth puts itself back: tool windows hidden,
     * popups cancelled, foreign dialogs closed (not the initials dialog), the arena tab selected.
     */
    private var ticks = 0
    // every 250 ms: no popup may stay open, because an open popup gets input before our lock; every 1 s: the rest of the heal
    private val heal = javax.swing.Timer(250) { closePopups(); if (++ticks % 4 == 0) healOnce() }.apply { isRepeats = true }
    private fun closePopups() {
        if (com.intellij.openapi.ui.popup.JBPopupFactory.getInstance().isPopupActive && !InitialsDialog.showing) {
            com.intellij.ide.IdeEventQueue.getInstance().popupManager.closeAllPopups(); healed++
        }
    }
    var healed = 0; private set
    private fun healOnce() {
        if (project.isDisposed) return
        val twm = com.intellij.openapi.wm.ToolWindowManager.getInstance(project)
        twm.toolWindowIds.mapNotNull { twm.getToolWindow(it) }.filter { it.isVisible }.forEach { it.hide(); healed++ }
        val frame = com.intellij.openapi.wm.WindowManager.getInstance().getFrame(project)
        for (w in java.awt.Window.getWindows()) {
            if (!w.isShowing || w == frame) continue
            if (w is java.awt.Dialog && (w as? javax.swing.JDialog)?.contentPane?.let { cp -> javax.swing.SwingUtilities.getAncestorOfClass(InitialsDialog::class.java, cp) } == null && !InitialsDialog.showing) {
                w.dispatchEvent(java.awt.event.WindowEvent(w, java.awt.event.WindowEvent.WINDOW_CLOSING)); healed++
            } else if (w !is java.awt.Dialog && w.width > 100 && w.height > 60 && w !is java.awt.Frame) { w.isVisible = false; healed++ }   // stray popups
        }
        val fem = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project)
        if (fem.selectedFiles.firstOrNull() != file) fem.openFile(file, true)
    }

    /** Unlocked: A, B, Space and M reach the game wherever the focus is in the main window; every other key and the mouse stay the IDE's. */
    private fun gameKey(e: java.awt.AWTEvent, game: Game): Boolean {
        if (e !is KeyEvent || InitialsDialog.showing || e.modifiersEx != 0) return false
        val typed = e.id == KeyEvent.KEY_TYPED
        if (if (typed) e.keyChar.lowercaseChar() !in "abm " else e.keyCode !in gameKeys) return false
        val frame = com.intellij.openapi.wm.WindowManager.getInstance().getFrame(project)
        if (java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().focusedWindow != frame) return false   // a dialog or a popup
        if (com.intellij.openapi.wm.ToolWindowManager.getInstance(project).activeToolWindowId != null) return false
        if (com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project).selectedFiles.firstOrNull() != file) return false
        if (e.id == KeyEvent.KEY_PRESSED) { if (e.keyCode == KeyEvent.VK_M) game.toggleSound() else game.press(e.keyCode) }
        return true
    }
    private val gameKeys = setOf(KeyEvent.VK_A, KeyEvent.VK_B, KeyEvent.VK_SPACE, KeyEvent.VK_M)

    private val dbg = System.getProperty("aor.monkey") != null
    private fun filter(e: java.awt.AWTEvent, game: Game): Boolean {
        if (dbg && ((e is java.awt.event.KeyEvent && e.id == KeyEvent.KEY_PRESSED && (e.modifiersEx and KeyEvent.META_DOWN_MASK) != 0) ||
                    (e is java.awt.event.MouseEvent && e.id == java.awt.event.MouseEvent.MOUSE_DRAGGED)))
            com.intellij.openapi.diagnostic.Logger.getInstance(Kiosk::class.java).warn("AOR lock saw: ${e.javaClass.simpleName} id=${e.id} ${(e as? KeyEvent)?.let { KeyEvent.getKeyText(it.keyCode) } ?: ""} src=${e.source?.javaClass?.simpleName}")
        if (e is java.awt.event.KeyEvent) {
            val staff = KeyEvent.CTRL_DOWN_MASK or KeyEvent.ALT_DOWN_MASK or KeyEvent.SHIFT_DOWN_MASK
            if (e.keyCode == KeyEvent.VK_Q && (e.modifiersEx and staff) == staff) { if (e.id == KeyEvent.KEY_PRESSED) Kiosk.close(); return true }
            // initials: plain letters, Enter, Backspace only — no Cmd/Ctrl/Alt (08.12 monkey test: Cmd+E/O… slipped through the dialog and opened 5 floating tool windows)
            val plain = (e.modifiersEx and (KeyEvent.META_DOWN_MASK or KeyEvent.CTRL_DOWN_MASK or KeyEvent.ALT_DOWN_MASK)) == 0
            if (InitialsDialog.showing && plain && (e.keyCode in KeyEvent.VK_A..KeyEvent.VK_Z || e.keyCode == KeyEvent.VK_ENTER || e.keyCode == KeyEvent.VK_BACK_SPACE || e.id == KeyEvent.KEY_TYPED)) return false
            if (e.id == KeyEvent.KEY_PRESSED && e.modifiersEx == 0 && !InitialsDialog.showing) { if (e.keyCode == KeyEvent.VK_M) game.toggleSound() else game.press(e.keyCode) }
            return true
        }
        return e is java.awt.event.MouseEvent   // clicks, wheel, drags, hover: none reach the IDE
    }

    fun close() {
        heal.stop()
        com.intellij.openapi.util.Disposer.dispose(lock)
        restoreChrome()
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
