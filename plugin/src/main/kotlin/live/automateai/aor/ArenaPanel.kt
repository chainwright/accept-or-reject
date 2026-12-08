package live.automateai.aor

import java.awt.BasicStroke
import java.awt.Color
import java.awt.Dimension
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.RoundRectangle2D
import javax.swing.JPanel
import javax.swing.Timer

/** Booth palette ("Line vs Line", the art direction notes §5). Gold = title holder, coral = challenger. */
object Booth {
    val STAGE = Color(0x0E0F13); val ISLAND = Color(0x1A1C22); val ISLAND2 = Color(0x24272F)
    val TEXT = Color(0xF3F4F6); val MUTED = Color(0xA3A8B5); val DIM = Color(0x8A8F9E)
    val GOLD = Color(0xF5C451); val CORAL = Color(0xFF6A5C); val LIVE = Color(0x3DDC84)
    fun mono(style: Int, size: Float): Font = Font("JetBrains Mono", style, 12).deriveFont(style, size)
}

/**
 * The fight band: names, a boxed timer, mirrored hp bars, two fighters as flat colour blocks with their action word,
 * the event word (HIT / COUNTER / PARRY / DODGED) popping between them, and "fired: line N" under each fighter.
 * The editors below it are the other half of the arena (LineTrace lights the same line there).
 */
class ArenaPanel : JPanel() {
    private var ticks: List<Tick> = emptyList()
    private var i = -1
    private var timer: Timer? = null
    private var banner: String = "YOUR TURN"
    private var sub: String = "NO CODING · PRESS A OR B · BEAT THE CHAMPION"
    private var champLabel = "CHAMPION"
    private var champSub = ""
    private var challLabel = "CHALLENGER"
    private var challSub = ""
    private var bannerColor = Booth.TEXT
    private var pop: Pair<String, Color>? = null
    private var popAge = 0

    init { preferredSize = Dimension(1200, 430); isOpaque = true; background = Booth.STAGE }

    fun setBanner(text: String, subline: String = "", color: Color = Booth.TEXT) { banner = text; sub = subline; bannerColor = color; repaint() }

    fun play(fight: FightResult, champ: String, champSubline: String, chall: String, challSubline: String,
             ticksPerSecond: Int = 10, onTick: (Tick) -> Unit = {}, onDone: () -> Unit) {
        timer?.stop()
        ticks = fight.ticks; i = 0; banner = ""; sub = ""; pop = null
        champLabel = champ; champSub = champSubline; challLabel = chall; challSub = challSubline
        ticks.firstOrNull()?.let(onTick)
        timer = Timer(1000 / ticksPerSecond) {
            if (i < ticks.size - 1) {
                i++
                val t = ticks[i]
                val w = eventWord(t)
                if (w != null) { pop = w; popAge = 0 } else popAge++
                onTick(t); repaint()
            } else { timer?.stop(); onDone() }
        }.also { it.start() }
        repaint()
    }

    private fun eventWord(t: Tick): Pair<String, Color>? = when {
        t.events.any { it == "0:counter" } -> "COUNTER!" to Booth.GOLD
        t.events.any { it == "1:counter" } -> "COUNTER!" to Booth.CORAL
        t.events.any { it.startsWith("0:parry") } -> "PARRY" to Booth.GOLD
        t.events.any { it.startsWith("1:parry") } -> "PARRY" to Booth.CORAL
        t.events.any { it.startsWith("0:dodged") } -> "DODGED" to Booth.GOLD
        t.events.any { it.startsWith("1:dodged") } -> "DODGED" to Booth.CORAL
        t.events.any { it.startsWith("0:hit") } -> "HIT" to Booth.GOLD
        t.events.any { it.startsWith("1:hit") } -> "HIT" to Booth.CORAL
        else -> null
    }

    override fun paintComponent(g0: Graphics) {
        val g = g0 as Graphics2D
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.color = Booth.STAGE; g.fillRect(0, 0, width, height)
        val s = (width / 1920.0).coerceIn(0.5, 2.0)        // laid out for a 1920 px wide screen
        fun px(v: Int) = (v * s).toInt()
        val t = ticks.getOrNull(i)
        val pad = px(24)

        // header: names, sub-lines, boxed timer, mirrored hp bars
        val hpA = t?.ahp ?: 150; val hpB = t?.bhp ?: 150
        g.font = Booth.mono(Font.BOLD, px(56).toFloat()); g.color = Booth.GOLD
        g.drawString("♛ $champLabel", pad, px(64))
        g.font = Booth.mono(Font.BOLD, px(20).toFloat()); g.color = Booth.MUTED
        g.drawString(champSub, pad, px(96))
        g.font = Booth.mono(Font.BOLD, px(56).toFloat()); g.color = Booth.CORAL
        g.drawString(challLabel, width - pad - g.fontMetrics.stringWidth(challLabel), px(64))
        g.font = Booth.mono(Font.BOLD, px(20).toFloat()); g.color = Booth.MUTED
        g.drawString(challSub, width - pad - g.fontMetrics.stringWidth(challSub), px(96))
        val boxW = px(200); val boxX = width / 2 - boxW / 2
        g.color = Booth.ISLAND
        g.fill(RoundRectangle2D.Double(boxX.toDouble(), px(8).toDouble(), boxW.toDouble(), px(120).toDouble(), px(20).toDouble(), px(20).toDouble()))
        val secs = if (t == null) "20.0" else String.format("%.1f", (i + 1) / 10.0)
        g.font = Booth.mono(Font.BOLD, px(72).toFloat()); g.color = if (t != null && i >= 150) Booth.CORAL else Booth.TEXT
        g.drawString(secs, width / 2 - g.fontMetrics.stringWidth(secs) / 2, px(86))
        g.font = Booth.mono(Font.PLAIN, px(16).toFloat()); g.color = Booth.DIM
        g.drawString("OF 20 S", width / 2 - g.fontMetrics.stringWidth("OF 20 S") / 2, px(116))
        val barY = px(112); val barH = px(30); val barW = boxX - pad - px(80)
        val rightBarX = boxX + boxW + px(80)
        g.color = Booth.ISLAND2; g.fillRect(pad, barY, barW, barH); g.fillRect(rightBarX, barY, barW, barH)
        g.color = Booth.GOLD; val wa = barW * hpA / 150; g.fillRect(pad + barW - wa, barY, wa, barH)   // drains toward the outside
        g.color = Booth.CORAL; val wb = barW * hpB / 150; g.fillRect(rightBarX, barY, wb, barH)
        g.font = Booth.mono(Font.BOLD, px(30).toFloat())
        g.color = Booth.GOLD; g.drawString("$hpA", boxX - px(70), barY + px(26))
        g.color = Booth.CORAL; g.drawString("$hpB", boxX + boxW + px(14), barY + px(26))

        // the arena island
        val ax = pad; val ay = px(160); val aw = width - 2 * pad; val ah = height - ay - pad
        g.color = Booth.ISLAND
        g.fill(RoundRectangle2D.Double(ax.toDouble(), ay.toDouble(), aw.toDouble(), ah.toDouble(), px(20).toDouble(), px(20).toDouble()))
        val floorY = ay + ah - px(70)
        g.color = Booth.ISLAND2; g.stroke = BasicStroke(px(4).toFloat()); g.drawLine(ax + px(40), floorY, ax + aw - px(40), floorY)

        if (t == null || banner.isNotEmpty()) {   // attract / result state (the header above keeps the final hp)
            g.font = Booth.mono(Font.BOLD, px(96).toFloat()); g.color = bannerColor
            g.drawString(banner, width / 2 - g.fontMetrics.stringWidth(banner) / 2, ay + ah / 2)
            g.font = Booth.mono(Font.BOLD, px(28).toFloat()); g.color = Booth.MUTED
            g.drawString(sub, width / 2 - g.fontMetrics.stringWidth(sub) / 2, ay + ah / 2 + px(56))
            return
        }
        val block = px(120); val inner = aw - px(80) - block
        fun xOf(x: Double) = ax + px(40) + (x / 10.0 * inner).toInt()
        val xa = xOf(t.ax); val xb = xOf(t.bx).coerceAtLeast(xa + block + px(8))
        fighter(g, xa, floorY - block, block, Booth.GOLD, t.aact, left = true, s = s)
        fighter(g, xb, floorY - block, block, Booth.CORAL, t.bact, left = false, s = s)

        // event word between the fighters, held for a few ticks
        val p = pop
        if (p != null && popAge < 4) {
            g.font = Booth.mono(Font.BOLD, px(76).toFloat())
            val wx = (xa + block + xb) / 2 - g.fontMetrics.stringWidth(p.first) / 2; val wy = floorY - block - px(24)
            g.color = Color(0, 0, 0, 200); g.drawString(p.first, wx + px(5), wy + px(5))
            g.color = p.second; g.drawString(p.first, wx, wy)
        }
        // what fired, under the track, in each fighter's colour
        g.font = Booth.mono(Font.BOLD, px(24).toFloat())
        g.color = Booth.GOLD; g.drawString("fired: line ${t.aLine?.substringBefore(':') ?: "–"} · ${t.aact}", ax + px(40), floorY + px(44))
        val fb = "fired: line ${t.bLine?.substringBefore(':') ?: "–"} · ${t.bact}"
        g.color = Booth.CORAL; g.drawString(fb, ax + aw - px(40) - g.fontMetrics.stringWidth(fb), floorY + px(44))
    }

    private fun fighter(g: Graphics2D, x: Int, y: Int, size: Int, c: Color, act: String, left: Boolean, s: Double) {
        g.color = if (act == "dodge") Color(c.red, c.green, c.blue, 120) else c
        g.fill(RoundRectangle2D.Double(x.toDouble(), y.toDouble(), size.toDouble(), size.toDouble(), 14 * s, 14 * s))
        if (act == "shield") {
            g.stroke = BasicStroke((6 * s).toFloat()); g.color = c
            g.drawRoundRect(x - (12 * s).toInt(), y - (12 * s).toInt(), size + (24 * s).toInt(), size + (24 * s).toInt(), (20 * s).toInt(), (20 * s).toInt())
        }
        val word = act.uppercase()
        g.font = Booth.mono(Font.BOLD, (48 * s).toFloat()); g.color = c
        val w = g.fontMetrics.stringWidth(word)
        g.drawString(word, if (left) x - w - (20 * s).toInt() else x + size + (20 * s).toInt(), y + size / 2 + (16 * s).toInt())
    }
}
