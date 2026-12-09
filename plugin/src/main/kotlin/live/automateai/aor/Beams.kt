package live.automateai.aor

import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.LogicalPosition
import java.awt.*
import java.awt.geom.CubicCurve2D
import javax.swing.JComponent
import javax.swing.SwingUtilities
import javax.swing.plaf.LayerUI

/**
 * Review r8 (ADV-03-1, ADV-WOW-2): when a fighter's move comes from a new line of code, a beam runs from that line in the editor
 * up to the fighter for 300 ms, so cause and effect are one picture: this line, that move. Drawn on a JLayer over the whole
 * booth panel, because the editors and the arena are separate components.
 */
class Beams(private val arena: ArenaPanel) : LayerUI<JComponent>() {
    private class Beam(val editor: Editor, val line: Int, val side: Int, val color: Color, val born: Long)
    private val beams = ArrayList<Beam>()
    private var layer: JComponent? = null
    private val timer = javax.swing.Timer(16) { if (beams.isEmpty()) (it.source as javax.swing.Timer).stop(); layer?.repaint() }

    override fun installUI(c: JComponent) { super.installUI(c); layer = c }

    fun fire(editor: Editor, line: Int, side: Int, color: Color) {
        beams.removeAll { it.side == side }
        beams.add(Beam(editor, line, side, color, System.currentTimeMillis()))
        if (!timer.isRunning) timer.start()
    }

    override fun paint(g: Graphics, c: JComponent) {
        super.paint(g, c)
        val now = System.currentTimeMillis()
        beams.removeAll { now - it.born > LIFE }
        if (beams.isEmpty()) return
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        for (b in beams) {
            val to = arena.fighterAnchor(b.side) ?: continue
            val content = b.editor.contentComponent
            if (!content.isShowing || b.line >= b.editor.document.lineCount) continue
            val p = b.editor.logicalPositionToXY(LogicalPosition(b.line, 0))
            val from = SwingUtilities.convertPoint(content, Point(p.x, p.y + b.editor.lineHeight / 2), c)
            val end = SwingUtilities.convertPoint(arena, to, c)
            val k = 1f - (now - b.born).toFloat() / LIFE
            val w = (6f * arena.scaleNow()).coerceAtLeast(3f)
            val curve = CubicCurve2D.Double(from.x.toDouble(), from.y.toDouble(), from.x.toDouble(), (from.y + end.y) / 2.0,
                end.x.toDouble(), (from.y + end.y) / 2.0, end.x.toDouble(), end.y.toDouble())
            g2.stroke = BasicStroke(w * 3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            g2.color = Color(b.color.red, b.color.green, b.color.blue, (60 * k).toInt()); g2.draw(curve)
            g2.stroke = BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            g2.color = Color(b.color.red, b.color.green, b.color.blue, (230 * k).toInt()); g2.draw(curve)
            g2.fillOval(from.x - (w * 1.2).toInt(), from.y - (w * 1.2).toInt(), (w * 2.4).toInt(), (w * 2.4).toInt())
        }
        g2.dispose()
    }

    companion object { const val LIFE = 300L }
}
