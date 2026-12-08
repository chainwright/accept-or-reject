package live.automateai.aor

import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.editor.markup.HighlighterLayer
import com.intellij.openapi.editor.markup.TextAttributes
import com.intellij.openapi.fileTypes.FileTypeManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.util.Disposer
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Dimension
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import java.awt.RenderingHints
import java.awt.event.KeyEvent
import javax.swing.Action
import javax.swing.BorderFactory
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JTextArea
import javax.swing.KeyStroke
import javax.swing.Timer

/**
 * The 10-s choice ("Line vs Line", the art direction notes §3): change A | champion | change B, each in a real read-only
 * IDE editor with the changed line in the diff's green, a big plain-English sentence per side, keycaps A / B,
 * and a countdown as 10 bars plus a big number. Press A or B (or click). If time runs out, one is picked at random.
 */
class RoundDialog(
    private val project: Project,
    parent: java.awt.Component,
    private val offer: Offer,
    private val lineA: String,
    private val lineB: String,
    private val champion: String,
    private val seconds: Int = 10,
) : DialogWrapper(parent, false) {
    var choice = 0; private set
    var timedOut = false; private set
    private var left = seconds * 10                  // tenths
    private val bars = Countdown()
    private val tick = Timer(100) {
        left--
        bars.repaint()
        if (left <= 0) { timedOut = true; choice = if (Math.random() < 0.5) 1 else 2; close(OK_EXIT_CODE) }
    }

    init {
        title = "Accept or Reject"
        isModal = true
        setUndecorated(true)
        init()
        tick.start()
    }

    private inner class Countdown : JComponent() {
        init { preferredSize = Dimension(1800, 150) }
        override fun paintComponent(g0: Graphics) {
            val g = g0 as Graphics2D
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g.color = Booth.STAGE; g.fillRect(0, 0, width, height)
            val numW = 200; val gap = 10; val bw = (width - numW - 9 * gap - 40) / 10
            val lit = (left + 9) / 10
            for (k in 0 until 10) { g.color = if (k < lit) Booth.TEXT else Booth.ISLAND2; g.fillRect(20 + k * (bw + gap), 8, bw, 12) }
            g.font = Booth.mono(Font.BOLD, 64f); g.color = Booth.TEXT
            g.drawString("PICK ONE. IT FIGHTS.", 20, 96)
            g.font = Booth.mono(Font.BOLD, 22f); g.color = Booth.MUTED
            g.drawString("NO CODING · PRESS A OR B · $who two changes to the champion; yours fights it for 20 s", 22, 134)
            val n = "${(left + 9) / 10}"
            g.font = Booth.mono(Font.BOLD, 120f); g.color = if (left <= 30) Booth.CORAL else Booth.TEXT
            g.drawString(n, width - 20 - g.fontMetrics.stringWidth(n), 140)
        }
    }

    // say honestly where the pair came from: Junie just now, Junie earlier (reserve), or the arena's own test fights
    private val who = when (offer.source) { "LIVE" -> "Junie wrote"; "CACHED" -> "Junie's earlier ideas, as"; else -> "The arena tested" }

    // the header comment is for Junie, not for the visitor: hide it on this screen
    private fun shown(text: String) = text.lines().dropWhile { it.trimStart().startsWith("//") }.joinToString("\n")

    private fun viewer(full: String, changed: String?, size: Int, wrap: Boolean = true): Editor {
        val text = shown(full)
        val doc = EditorFactory.getInstance().createDocument(text)
        val ed = EditorFactory.getInstance().createViewer(doc, project)
        (ed as? com.intellij.openapi.editor.ex.EditorEx)?.highlighter =
            com.intellij.openapi.editor.highlighter.EditorHighlighterFactory.getInstance()
                .createEditorHighlighter(project, FileTypeManager.getInstance().getFileTypeByExtension("js"))
        ed.settings.apply { isLineNumbersShown = true; isFoldingOutlineShown = false; additionalLinesCount = 0; isUseSoftWraps = wrap; isCaretRowShown = false }
        Booth.readableComments(ed); ed.colorsScheme.editorFontSize = size
        if (changed != null) {
            val idx = text.lines().indexOfFirst { it.trim() == changed.trim() }
            if (idx >= 0) ed.markupModel.addLineHighlighter(idx, HighlighterLayer.SELECTION - 1, TextAttributes().apply { backgroundColor = Color(0x22331F) })
        }
        Disposer.register(disposable) { EditorFactory.getInstance().releaseEditor(ed) }
        return ed
    }

    private fun card(letter: String, why: String, ed: Editor): JPanel = JPanel(BorderLayout(0, 10)).apply {
        background = Booth.ISLAND; border = BorderFactory.createEmptyBorder(18, 18, 18, 18)
        val key = JLabel(" $letter ").apply { font = Booth.mono(Font.BOLD, 72f); foreground = Booth.STAGE; isOpaque = true; background = Booth.TEXT }
        val sentence = JTextArea(why.ifBlank { "(no summary)" }).apply {
            font = Booth.mono(Font.BOLD, 34f); foreground = Booth.TEXT; background = Booth.ISLAND
            lineWrap = true; wrapStyleWord = true; isEditable = false; isFocusable = false
        }
        val chip = JLabel(if (offer.source == "AUTO") " AUTO · arena " else " ${offer.source} · Junie ").apply {
            font = Booth.mono(Font.BOLD, 18f); isOpaque = true; foreground = Booth.STAGE
            background = if (offer.source == "LIVE") Booth.LIVE else Booth.DIM
        }
        add(JPanel(BorderLayout(16, 0)).apply { isOpaque = false; add(key, BorderLayout.WEST); add(sentence, BorderLayout.CENTER) }, BorderLayout.NORTH)
        add(ed.component, BorderLayout.CENTER)
        add(JPanel(BorderLayout()).apply { isOpaque = false; add(chip, BorderLayout.WEST) }, BorderLayout.SOUTH)
    }

    override fun createNorthPanel(): JComponent = bars

    override fun createCenterPanel(): JComponent {
        val a = viewer(offer.a.readText(), lineA, 24)
        val c = viewer(champion, null, 16, wrap = false)
        val b = viewer(offer.b.readText(), lineB, 24)
        val mid = JPanel(BorderLayout(0, 8)).apply {
            background = Booth.ISLAND; border = BorderFactory.createEmptyBorder(18, 12, 18, 12)
            add(JLabel("♛ CHAMPION").apply { font = Booth.mono(Font.BOLD, 26f); foreground = Booth.GOLD }, BorderLayout.NORTH)
            add(c.component, BorderLayout.CENTER)
            add(JLabel("«  accept  »").apply { font = Booth.mono(Font.BOLD, 22f); foreground = Booth.LIVE; horizontalAlignment = JLabel.CENTER }, BorderLayout.SOUTH)
        }
        val row = JPanel(GridBagLayout()).apply { background = Booth.STAGE }
        val gc = GridBagConstraints().apply { fill = GridBagConstraints.BOTH; weighty = 1.0; insets = java.awt.Insets(0, 8, 0, 8) }
        gc.gridx = 0; gc.weightx = 0.4; row.add(card("A", offer.whyA, a), gc)
        gc.gridx = 1; gc.weightx = 0.2; row.add(mid, gc)
        gc.gridx = 2; gc.weightx = 0.4; row.add(card("B", offer.whyB, b), gc)
        row.registerKeyboardAction({ choice = 1; close(OK_EXIT_CODE) }, KeyStroke.getKeyStroke(KeyEvent.VK_A, 0), JComponent.WHEN_IN_FOCUSED_WINDOW)
        row.registerKeyboardAction({ choice = 2; close(OK_EXIT_CODE) }, KeyStroke.getKeyStroke(KeyEvent.VK_B, 0), JComponent.WHEN_IN_FOCUSED_WINDOW)
        val screen = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration.bounds
        return JPanel(BorderLayout()).apply {
            background = Booth.STAGE; add(row, BorderLayout.CENTER)
            preferredSize = Dimension(screen.width - 40, screen.height - 260)
        }
    }

    override fun createActions(): Array<Action> = arrayOf(
        object : DialogWrapperAction("Accept A") { override fun doAction(e: java.awt.event.ActionEvent?) { choice = 1; close(OK_EXIT_CODE) } },
        object : DialogWrapperAction("Accept B") { override fun doAction(e: java.awt.event.ActionEvent?) { choice = 2; close(OK_EXIT_CODE) } },
    )

    override fun dispose() { tick.stop(); super.dispose() }
}
