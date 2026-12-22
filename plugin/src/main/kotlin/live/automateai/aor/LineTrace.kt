package live.automateai.aor

import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.markup.GutterIconRenderer
import com.intellij.openapi.editor.markup.HighlighterLayer
import com.intellij.openapi.editor.markup.RangeHighlighter
import com.intellij.openapi.editor.markup.TextAttributes
import java.awt.Color
import java.awt.Component
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import javax.swing.Icon

/**
 * Lights up, in a real IDE editor, the line of the bot that drove the current move, and keeps a ×N count per line
 * in the gutter. Fed with "line:col" from the arena (the exact branch that was evaluated).
 */
class LineTrace(private val editor: Editor, private val color: Color, private val onNewLine: (Editor, Int) -> Unit = { _, _ -> }) {
    private var lastLine = -1; private var lastBeam = 0L
    private val counts = HashMap<Int, Int>()
    private val gutter = HashMap<Int, RangeHighlighter>()
    private var band: RangeHighlighter? = null
    private val bandAttrs = TextAttributes().apply { backgroundColor = Color(color.red, color.green, color.blue, 70) }

    // branches start dim and light up the first time they fire; the ones still dim at the end never fired (dead code, in plain sight)
    private val dim = HashMap<Int, RangeHighlighter>()
    private val dimAttrs = TextAttributes().apply { foregroundColor = Color(0x5A5F6B) }

    fun arm() {
        dim.values.forEach { editor.markupModel.removeHighlighter(it) }; dim.clear()
        editor.document.text.lines().forEachIndexed { i, l ->
            if (Regex("\\?\\s*'\\w+'\\s*:").containsMatchIn(l)) dim[i] = editor.markupModel.addLineHighlighter(i, HighlighterLayer.SELECTION + 3, dimAttrs)
        }
    }

    private var flashTimer: javax.swing.Timer? = null
    private val flashAttrs = TextAttributes().apply { backgroundColor = Color(color.red, color.green, color.blue, 170) }

    /** Result screen (review r6 §14): scroll to [line] (0-based) and flash its band twice, 2 × 200 ms, then leave it lit. */
    fun flash(line: Int) {
        if (editor.isDisposed || line !in 0 until editor.document.lineCount) return
        flashTimer?.stop()
        editor.scrollingModel.scrollTo(com.intellij.openapi.editor.LogicalPosition(line, 0), com.intellij.openapi.editor.ScrollType.CENTER)
        fun setBand(a: TextAttributes?) {
            band?.let { if (it.isValid) editor.markupModel.removeHighlighter(it) }
            band = a?.let { editor.markupModel.addLineHighlighter(line, HighlighterLayer.SELECTION + 1, it) }
        }
        setBand(flashAttrs)
        var step = 0
        flashTimer = javax.swing.Timer(200) {
            step++
            if (editor.isDisposed) { flashTimer?.stop(); return@Timer }
            when (step) { 1, 3 -> setBand(null); 2 -> setBand(flashAttrs); else -> { setBand(bandAttrs); flashTimer?.stop() } }
        }.apply { start() }
    }

    fun reset() {
        flashTimer?.stop(); lastLine = -1
        dim.values.forEach { editor.markupModel.removeHighlighter(it) }; dim.clear()
        band?.let { editor.markupModel.removeHighlighter(it) }; band = null
        gutter.values.forEach { editor.markupModel.removeHighlighter(it) }; gutter.clear(); counts.clear()
    }

    /** [lineCol] is 1-based "line:col" from the arena, or null when the move came from an error. */
    fun fired(lineCol: String?) {
        val line = lineCol?.substringBefore(':')?.toIntOrNull()?.minus(1) ?: return
        if (line !in 0 until editor.document.lineCount) return
        // a beam on a new line, and again every 1.5 s on the same one, so a champion that runs one line all fight still shows it
        val now = System.currentTimeMillis()
        if (line != lastLine || now - lastBeam > 1500) { lastLine = line; lastBeam = now; onNewLine(editor, line) }
        dim.remove(line)?.let { editor.markupModel.removeHighlighter(it) }
        band?.let { editor.markupModel.removeHighlighter(it) }
        band = editor.markupModel.addLineHighlighter(line, HighlighterLayer.SELECTION + 1, bandAttrs)
        val n = (counts[line] ?: 0) + 1
        counts[line] = n
        gutter.remove(line)?.let { editor.markupModel.removeHighlighter(it) }
        gutter[line] = editor.markupModel.addLineHighlighter(line, HighlighterLayer.SELECTION + 2, null).apply {
            gutterIconRenderer = CountIcon("×$n", color)
        }
    }

    private class CountIcon(private val text: String, private val color: Color) : GutterIconRenderer(), Icon {
        private val font = Font(Font.MONOSPACED, Font.BOLD, 12)
        override fun getIcon(): Icon = this
        override fun getTooltipText() = "fired $text"
        override fun equals(other: Any?) = other is CountIcon && other.text == text
        override fun hashCode() = text.hashCode()
        override fun getIconWidth() = 34
        override fun getIconHeight() = 14
        override fun paintIcon(c: Component?, g0: Graphics, x: Int, y: Int) {
            val g = g0.create() as Graphics2D
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g.font = font; g.color = color
            g.drawString(text, x, y + 12)
            g.dispose()
        }
    }
}

/** A keycap ("A" / "B") in the gutter of a Junie hunk during the choice. */
class KeyCapIcon(private val letter: String, private val color: Color) : GutterIconRenderer(), Icon {
    override fun getIcon(): Icon = this
    override fun getTooltipText() = "press $letter"
    override fun equals(other: Any?) = other is KeyCapIcon && other.letter == letter
    override fun hashCode() = letter.hashCode()
    // the gutter scales icons with the editor font (22 pt on the booth): 26 px came out 1.4 lines tall and B covered half of A
    override fun getIconWidth() = 22
    override fun getIconHeight() = 17
    override fun paintIcon(c: Component?, g0: Graphics, x: Int, y: Int) {
        val g = g0.create() as Graphics2D
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.color = color; g.fillRoundRect(x, y, 20, 17, 4, 4)
        g.font = Font(Font.MONOSPACED, Font.BOLD, 14); g.color = Color(0x0E0F13)
        g.drawString(letter, x + 10 - g.fontMetrics.stringWidth(letter) / 2, y + 13)
        g.dispose()
    }
}
