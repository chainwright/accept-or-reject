package live.automateai.aor

import com.intellij.diff.DiffContentFactory
import com.intellij.diff.DiffManager
import com.intellij.diff.requests.SimpleDiffRequest
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBLabel
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.Font
import javax.swing.Action
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.Timer

/** The play surface: the IDE's own diff viewer with Junie's two one-line changes. The visitor has [seconds] to accept one.
 *  If time runs out, one is picked at random and the dialog says so. */
class RoundDialog(
    private val project: Project,
    parent: java.awt.Component,
    private val offer: Offer,
    private val lineA: String,
    private val lineB: String,
    private val seconds: Int = 10,
) : DialogWrapper(parent, false) {
    var choice = 0; private set
    var timedOut = false; private set
    private val countdown = JBLabel()
    private var left = seconds
    private val tick = Timer(1000) {
        left--
        countdown.text = "$left s"
        if (left <= 0) { timedOut = true; choice = if (Math.random() < 0.5) 1 else 2; close(OK_EXIT_CODE) }
    }

    init {
        title = "Accept or Reject"
        isModal = true
        init()
        tick.start()
    }

    override fun createNorthPanel(): JComponent = JPanel(BorderLayout()).apply {
        val chip = JBLabel(" ${offer.source} ").apply {
            isOpaque = true
            background = if (offer.source == "LIVE") JBColor(0x2E7D32, 0x43A047) else JBColor(0x757575, 0x9E9E9E)
            foreground = JBColor.WHITE
            toolTipText = if (offer.source == "LIVE") "Junie wrote this pair for you, ${"%.0f".format(offer.secs)} s ago" else "Junie was too slow, so this is a pair from the tested reserve"
        }
        val head = JBLabel("Junie offers two changes to the champion bot. Accept one. It fights the champion next.").apply { font = font.deriveFont(Font.BOLD, 15f) }
        countdown.text = "$seconds s"; countdown.font = countdown.font.deriveFont(Font.BOLD, 22f)
        add(JPanel(BorderLayout(8, 0)).apply { add(chip, BorderLayout.WEST); add(head, BorderLayout.CENTER) }, BorderLayout.CENTER)
        add(countdown, BorderLayout.EAST)
    }

    override fun createCenterPanel(): JComponent {
        val f = DiffContentFactory.getInstance()
        val req = SimpleDiffRequest("Junie offers two changes", f.create(project, offer.a.readText()), f.create(project, offer.b.readText()), "Change A", "Change B")
        val panel = DiffManager.getInstance().createRequestPanel(project, disposable, null)
        panel.setRequest(req)
        // big plain-English line for visitors who do not read code; the code line itself is below it
        fun card(tag: String, why: String, code: String) = JPanel(BorderLayout()).apply {
            add(JBLabel("$tag  ${why.ifBlank { "(no summary)" }}").apply { font = font.deriveFont(Font.BOLD, 18f) }, BorderLayout.NORTH)
            add(JBLabel(code).apply { foreground = JBColor.GRAY }, BorderLayout.SOUTH)
        }
        val lines = JPanel(java.awt.GridLayout(2, 1, 0, 8)).apply {
            add(card("A", offer.whyA, lineA)); add(card("B", offer.whyB, lineB))
        }
        return JPanel(BorderLayout()).apply {
            add(panel.component, BorderLayout.CENTER); add(lines, BorderLayout.SOUTH)
            preferredSize = Dimension(1100, 440)
        }
    }

    override fun createActions(): Array<Action> = arrayOf(
        object : DialogWrapperAction("Accept A") { override fun doAction(e: java.awt.event.ActionEvent?) { choice = 1; close(OK_EXIT_CODE) } },
        object : DialogWrapperAction("Accept B") { override fun doAction(e: java.awt.event.ActionEvent?) { choice = 2; close(OK_EXIT_CODE) } },
    )

    override fun dispose() { tick.stop(); super.dispose() }
}
