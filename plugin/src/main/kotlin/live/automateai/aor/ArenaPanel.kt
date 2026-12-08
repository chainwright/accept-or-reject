package live.automateai.aor

import com.intellij.ui.JBColor
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Dimension
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import javax.swing.JPanel
import javax.swing.Timer

/** Plays a fight back from its ticks: two bots on a track, hp bars, the action each bot chose, hits and dodges. */
class ArenaPanel : JPanel() {
    private var ticks: List<Tick> = emptyList()
    private var i = -1
    private var timer: Timer? = null
    private var banner: String = "Waiting for the first visitor"
    private var champLabel = "CHAMPION"
    private var challLabel = "CHALLENGER"
    private val champColor = JBColor(Color(0x2F6FDE), Color(0x5B8DEF))
    private val challColor = JBColor(Color(0xE0592A), Color(0xF07A4F))

    init { preferredSize = Dimension(900, 300); isOpaque = true }

    fun setBanner(text: String) { banner = text; repaint() }

    /** Plays [fight] at [ticksPerSecond]; calls [onDone] on the UI thread when the last tick is shown. */
    fun play(fight: FightResult, champ: String, chall: String, ticksPerSecond: Int = 10, onTick: (Tick) -> Unit = {}, onDone: () -> Unit) {
        timer?.stop()
        ticks = fight.ticks; i = 0; champLabel = champ; challLabel = chall; banner = ""
        ticks.firstOrNull()?.let(onTick)
        timer = Timer(1000 / ticksPerSecond) {
            if (i < ticks.size - 1) { i++; onTick(ticks[i]); repaint() } else { timer?.stop(); onDone() }
        }.also { it.start() }
        repaint()
    }

    override fun paintComponent(g0: Graphics) {
        super.paintComponent(g0)
        val g = g0 as Graphics2D
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = JBColor.background(); g.fillRect(0, 0, width, height)
        val pad = 40; val trackY = height * 2 / 3; val w = width - 2 * pad
        g.color = JBColor.border(); g.stroke = BasicStroke(3f); g.drawLine(pad, trackY, pad + w, trackY)
        val t = ticks.getOrNull(i)
        if (t == null) {
            g.color = JBColor.foreground(); g.font = g.font.deriveFont(Font.BOLD, 22f)
            g.drawString(banner, pad, height / 2); return
        }
        val r = 22; val inner = w - 2 * (r + 10)
        fun xOf(x: Double) = pad + r + 10 + (x / 10.0 * inner).toInt()
        bot(g, xOf(t.ax), trackY, champColor, t.aact, t.events, "0", -1)
        bot(g, xOf(t.bx), trackY, challColor, t.bact, t.events, "1", 1)
        hpBar(g, pad, 20, w / 2 - 20, t.ahp, champColor, champLabel)
        hpBar(g, pad + w / 2 + 20, 20, w / 2 - 20, t.bhp, challColor, challLabel)
        g.color = JBColor.foreground(); g.font = g.font.deriveFont(Font.PLAIN, 14f)
        g.drawString(String.format("%.1f s", (i + 1) / 10.0), pad + w / 2 - 18, height - 12)
        if (banner.isNotEmpty()) { g.font = g.font.deriveFont(Font.BOLD, 22f); g.drawString(banner, pad, height / 2 - 20) }
    }

    private fun bot(g: Graphics2D, x: Int, y: Int, c: Color, act: String, ev: List<String>, who: String, side: Int) {
        val r = 22
        g.color = c
        when (act) {
            "shield" -> { g.stroke = BasicStroke(4f); g.drawArc(x - r - 8, y - 2 * r - 8, 2 * r + 16, 2 * r + 16, 0, 360) }
            "dodge" -> { g.color = Color(c.red, c.green, c.blue, 110) }
        }
        g.fillOval(x - r, y - 2 * r, 2 * r, 2 * r)
        g.color = JBColor.foreground(); g.font = g.font.deriveFont(Font.BOLD, 13f)
        // labels sit on the outer side of each bot so two bots in contact never overlap their text
        val lw = g.fontMetrics.stringWidth(act)
        g.drawString(act, if (side < 0) x - lw + r / 2 else x - r / 2, y + 22 + (if (side > 0) 18 else 0))
        val mark = when {
            ev.any { it.startsWith("$who:hit") } -> "HIT"
            ev.contains("$who:counter") -> "COUNTER"
            ev.contains("$who:dodged") -> "DODGED"
            ev.contains("$who:parry") -> "PARRY"
            else -> null
        }
        if (mark != null) { g.color = JBColor(Color(0xC62828), Color(0xFF6E6E)); g.drawString(mark, x - g.fontMetrics.stringWidth(mark) / 2, y - 2 * r - 14) }
    }

    private fun hpBar(g: Graphics2D, x: Int, y: Int, w: Int, hp: Int, c: Color, label: String) {
        g.color = JBColor.border(); g.drawRect(x, y + 18, w, 14)
        g.color = c; g.fillRect(x + 1, y + 19, ((w - 1) * hp / 150.0).toInt().coerceAtLeast(0), 13)
        g.color = JBColor.foreground(); g.font = g.font.deriveFont(Font.BOLD, 13f); g.drawString("$label  $hp", x, y + 12)
    }
}
