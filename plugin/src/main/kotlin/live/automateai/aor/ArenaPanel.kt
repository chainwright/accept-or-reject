package live.automateai.aor

import java.awt.AlphaComposite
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
import kotlin.math.max
import kotlin.math.min

/** Booth palette ("Line vs Line", the art direction notes §5). Gold = title holder, coral = challenger. */
object Booth {
    val STAGE = Color(0x0E0F13); val ISLAND = Color(0x1A1C22); val ISLAND2 = Color(0x24272F)
    val TEXT = Color(0xF3F4F6); val MUTED = Color(0xA3A8B5); val DIM = Color(0x8A8F9E)
    val GOLD = Color(0xF5C451); val CORAL = Color(0xFF6A5C); val LIVE = Color(0x3DDC84)
    // the two Junie hunks during the choice: diff green for A, blue-violet for B (kept off gold and coral, review r2 §10)
    val A_KEY = Color(0x4CC38A); val B_KEY = Color(0x8B7CF6); val A_HUNK = Color(0x22331F); val B_HUNK = Color(0x2A2747)
    fun mono(style: Int, size: Float): Font = Font("JetBrains Mono", style, 12).deriveFont(style, size)

    /** Comments carry the plain-English sentence for visitors: the IDE's default comment grey is 3.2:1 on our islands
     *  (review r2, WCAG 1.4.3). Give each booth editor its own scheme copy with comments at #9EA3AD (≥ 4.5:1). */
    fun readableComments(ed: com.intellij.openapi.editor.Editor) {
        val ex = ed as? com.intellij.openapi.editor.ex.EditorEx ?: return
        val scheme = com.intellij.openapi.editor.colors.EditorColorsManager.getInstance().globalScheme.clone() as com.intellij.openapi.editor.colors.EditorColorsScheme
        val attrs = com.intellij.openapi.editor.markup.TextAttributes(Color(0x9EA3AD), null, null, null, Font.ITALIC)
        for (k in listOf(com.intellij.openapi.editor.DefaultLanguageHighlighterColors.LINE_COMMENT, com.intellij.openapi.editor.DefaultLanguageHighlighterColors.BLOCK_COMMENT)) scheme.setAttributes(k, attrs)
        ex.colorsScheme = scheme
    }
}

/**
 * The fight band: names, a boxed timer, mirrored hp bars, two fighters as flat colour blocks with their action word,
 * the event word popping between them, and "fired: line N" under each fighter.
 * Effects (team brief, "wow everywhere"): hit-stop + shake on every hit, sparks in the attacker's colour, hp bars that
 * drain with a white trail, event words that punch in, glow on the fighters, a pulsing coral timer in the last 5 s,
 * a white flash on KO, and the winning line of code lifting into the NEW CHAMPION banner.
 * The editors below are the other half of the arena (LineTrace lights the same line there).
 */
class ArenaPanel : JPanel() {
    private var ticks: List<Tick> = emptyList()
    private var i = -1
    private var timer: Timer? = null
    private var banner: String = "YOUR TURN"
    private var sub: String = "NO CODING · PRESS A OR B · BEAT THE CHAMPION"
    private var bannerLine: String = ""
    private var bannerAge = 0
    private var champLabel = "CHAMPION"
    private var champSub = ""
    private var challLabel = "CHALLENGER"
    private var challSub = ""
    private var bannerColor = Booth.TEXT
    private var pop: Pair<String, Color>? = null
    private var popFrames = 99
    private var popTick = -10   // the tick the word belongs to: shown on that tick and the next only (review r4: PARRY over shield/shield)

    // effects state, advanced by a 60 fps timer
    private var shake = 0.0
    private var flash = 0.0
    private var hold = 0                           // hit-stop: ticks to freeze
    private var trailA = 150.0; private var trailB = 150.0
    private var restHpA = 150
    private var frame = 0
    private data class Spark(var x: Double, var y: Double, var vx: Double, var vy: Double, var life: Int, val c: Color)
    private val sparks = ArrayList<Spark>()
    private var lastXa = 0; private var lastXb = 0; private var lastFloor = 0; private var lastBlock = 0
    private val fx = Timer(16) { stepFx() }.apply { start() }

    init { preferredSize = Dimension(1200, 430); isOpaque = true; background = Booth.STAGE }

    /** Attract loop: replays [fight] under a dimmed "YOUR TURN" until [stopAttract] is called. */
    private var attract: Timer? = null
    private var attractText: Pair<String, String>? = null
    fun startAttract(fight: FightResult?, text: String, subline: String) {
        stopAttract()
        if (fight == null || fight.ticks.isEmpty()) { setBanner(text, subline, keys = true); return }
        var k = 0
        attractText = text to subline
        attract = Timer(100) {
            ticks = fight.ticks; i = k; banner = ""
            ticks.getOrNull(k)?.let { react(it) }
            k = (k + 1) % fight.ticks.size
            repaint()
        }.also { it.start() }
    }
    val bannerText get() = banner

    /** The 10-s choice drawn in the arena band (review r2: no separate dialog; the code below shows Junie's two hunks). */
    class Choice(val name: String, val whyA: String, val whyB: String, val sub: String, var left: Int, var picked: Int = 0)
    var choice: Choice? = null
        set(v) { field = v; if (v != null) { timer?.stop(); stopAttract(); banner = "" }; repaint() }

    private fun paintChoice(g: Graphics2D, c: Choice, px: (Int) -> Int) {
        val pad = px(24)
        // 10 countdown bars and the big number
        val numW = px(220); val gap = px(10); val bw = (width - 2 * pad - numW - 9 * gap) / 10
        val lit = (c.left + 9) / 10
        for (k in 0 until 10) { g.color = if (k < lit) Booth.TEXT else Booth.ISLAND2; g.fillRect(pad + k * (bw + gap), px(14), bw, px(14)) }
        val n = "$lit"
        g.font = Booth.mono(Font.BOLD, px(170).toFloat()); g.color = if (c.left <= 30) Booth.CORAL else Booth.TEXT
        g.drawString(n, width - pad - g.fontMetrics.stringWidth(n), px(160))
        g.font = Booth.mono(Font.BOLD, px(84).toFloat()); g.color = Booth.TEXT
        g.drawString("BEAT ${if (c.name == "CHAMPION") "THE CHAMPION" else c.name}. PICK ONE.", pad, px(118))
        subFont(g, c.sub, width - 2 * pad - numW, px(36), px(24)); g.color = Booth.MUTED   // review r4: 24 px was too small for 2 m
        g.drawString(c.sub, pad + px(4), px(164))
        // two cards: keycap + the plain-English sentence; the picked one lights up, the other fades
        val top = px(192); val ch = height - top - px(16); val cw = (width - 2 * pad - px(24)) / 2
        for (k in 0..1) {
            val x = pad + k * (cw + px(24))
            val col = if (k == 0) Booth.A_KEY else Booth.B_KEY
            val faded = c.picked != 0 && c.picked != k + 1
            g.composite = java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, if (faded) 0.25f else 1f)
            g.color = if (c.picked == k + 1) col.brighter() else Booth.ISLAND; g.fillRoundRect(x, top, cw, ch, px(18), px(18))
            g.color = col; g.fillRect(x, top, px(10), ch)
            val key = px(120)
            g.color = Booth.TEXT; g.fillRoundRect(x + px(30), top + (ch - key) / 2, key, key, px(14), px(14))
            g.font = Booth.mono(Font.BOLD, px(96).toFloat()); g.color = Booth.STAGE
            val letter = if (k == 0) "A" else "B"
            g.drawString(letter, x + px(30) + key / 2 - g.fontMetrics.stringWidth(letter) / 2, top + (ch - key) / 2 + key - px(24))
            g.font = Booth.mono(Font.BOLD, px(38).toFloat()); g.color = Booth.TEXT
            val tx = x + px(30) + key + px(28); val tw = x + cw - tx - px(24)
            val lines = wrap(g, if (k == 0) c.whyA else c.whyB, tw).take(3)
            val y0 = top + ch / 2 - lines.size * px(50) / 2 + px(36)          // block of lines centred on the keycap
            lines.forEachIndexed { i, line -> g.drawString(line, tx, y0 + i * px(50)) }
            g.composite = java.awt.AlphaComposite.SrcOver
        }
    }

    private fun wrap(g: Graphics2D, text: String, w: Int): List<String> {
        val out = mutableListOf<String>(); var line = ""
        for (word in text.ifBlank { "(no summary)" }.split(" ")) {
            val tryLine = if (line.isEmpty()) word else "$line $word"
            if (g.fontMetrics.stringWidth(tryLine) > w && line.isNotEmpty()) { out += line; line = word } else line = tryLine
        }
        if (line.isNotEmpty()) out += line
        return out
    }
    fun stopAttract() { attract?.stop(); attract = null; attractText = null }

    /** The header between fights (fan loop, review r2): the current champion by name, and who is next. */
    fun setHeader(champ: String, champSubline: String, chall: String, challSubline: String, champHp: Int = 150) {
        champLabel = champ; champSub = champSubline; challLabel = chall; challSub = challSubline; restHpA = champHp
        i = -1; winnerSide = 0; trailA = champHp.toDouble(); repaint()   // between fights: full bars, no winner mark (review r3: the new name sat over the old fight's bars)
    }
    /** The winner's initials replace "VISITOR n" on the result screen header (08.12: header said VISITOR 2 while the card said LEO). */
    fun renameChallenger(name: String) { challLabel = name; repaint() }
    /** Result screen: 1 champion side won, 2 challenger side won; the bars stay frozen at the final hp. */
    var winnerSide = 0
        set(v) { field = v; repaint() }
    /** WINNER, or HOLDS for a standoff (review r4: a standoff showed WINNER under the champion). */
    var winnerWord = "WINNER"

    /** QR of the visitor's bot, drawn on the result screen (fan loop: take your bot home). Null hides it. */
    var qr: java.awt.image.BufferedImage? = null
        set(v) { field = v; repaint() }
    var qrCaption = ""

    /** The champion card (review r6 §14 "OUR TOP SOLUTION"): for 6 s the result is a card you photograph or scan, then it
     *  shrinks to the top-right corner of the ready screen for 10 s. Every field comes from the fight result. */
    class ResultCard(var tag: String, val outcome: String, val line: String, val sentence: String, val tail: String)
    var card: ResultCard? = null
        set(v) { field = v; cornerAt = 0L; cornerTimer?.stop(); repaint() }
    private var cornerAt = 0L
    private var cornerTimer: Timer? = null
    /** True while the full card is the result screen (not yet shrunk to the corner). */
    val cardOnResult get() = card != null && cornerAt == 0L
    /** Ready screen: the card moves to the top-right corner for [ms], then goes and the plain QR stays, as on the idle screen. */
    fun cardToCorner(ms: Int = 10_000) {
        val c = card ?: return
        cornerAt = System.currentTimeMillis(); bannerAge = 0
        cornerTimer?.stop()
        cornerTimer = Timer(ms) { if (card === c) card = null }.apply { isRepeats = false; start() }
        repaint()
    }
    /** What the last frame drew for the card, for the fit test: every text box must sit inside [card] and clear of [qr]. */
    class CardLayout(val island: java.awt.Rectangle, val card: java.awt.Rectangle, val qr: java.awt.Rectangle?, val texts: List<Pair<String, java.awt.Rectangle>>, val keepLeftOf: Int = 0, val keepRightOf: Int = 0)
    var lastCardLayout: CardLayout? = null; private set

    private var bannerKeys = false
    fun setBanner(text: String, subline: String = "", color: Color = Booth.TEXT, line: String = "", keys: Boolean = false) {
        banner = text; sub = subline; bannerColor = color; bannerLine = line; bannerAge = 0; bannerKeys = keys; repaint()
    }
    /** Swap a name inside the current banner without restarting its animation. */
    fun renameInBanner(from: String, to: String) { sub = sub.replace(from, to); banner = banner.replace(from, to); repaint() }

    fun play(fight: FightResult, champ: String, champSubline: String, chall: String, challSubline: String,
             ticksPerSecond: Int = 10, onTick: (Tick) -> Unit = {}, onDone: () -> Unit) {
        timer?.stop(); stopAttract()
        ticks = fight.ticks; i = 0; banner = ""; sub = ""; bannerLine = ""; pop = null; sparks.clear(); trailA = 150.0; trailB = 150.0
        winnerSide = 0
        champLabel = champ; champSub = champSubline; challLabel = chall; challSub = challSubline
        ticks.firstOrNull()?.let(onTick)
        timer = Timer(1000 / ticksPerSecond) {
            if (hold > 0) { hold--; return@Timer }
            if (i < ticks.size - 1) {
                i++
                val t = ticks[i]
                react(t)
                onTick(t); repaint()
            } else {
                timer?.stop()
                if (fight.reason == "ko") { flash = 1.0; shake = 18.0 }
                onDone()
            }
        }.also { it.start() }
        repaint()
    }

    /** Turns a tick's events into effects: event word, hit-stop, shake, sparks. */
    private fun react(t: Tick) {
        val w = eventWord(t) ?: return
        pop = w; popFrames = 0; popTick = i
        val big = w.first.startsWith("COUNTER") || w.first.startsWith("HIT")
        if (big) { hold = 1; shake = if (w.first.startsWith("COUNTER")) 14.0 else 8.0 }
        // sparks fly from the one who got hit, in the attacker's colour
        // BLOCKED is coloured by the blocker, who took the (cut) blow: the sparks fly from them
        val hitRight = if (w.first.startsWith("BLOCKED")) w.second != Booth.GOLD else w.second == Booth.GOLD
        val x = if (hitRight) lastXb + lastBlock * 0.2 else lastXa + lastBlock * 0.8
        val y = lastFloor - lastBlock * 0.5
        repeat(if (big) 26 else 12) {
            val ang = Math.random() * Math.PI * 2; val sp = 3 + Math.random() * 9
            sparks += Spark(x, y, Math.cos(ang) * sp, Math.sin(ang) * sp - 3, 22 + (Math.random() * 14).toInt(), w.second)
        }
    }

    /** The caption's line box: 27 px (about 20 px cap, review r6 2-m floor), shrunk only to fit its width. */
    private fun capHeight(g: Graphics2D, px: (Int) -> Int): Int { g.font = Booth.mono(Font.BOLD, px(27).toFloat()); return g.fontMetrics.ascent + px(8) }

    /** The code itself on a white square of [side] px: a 3-module white quiet zone, modules scaled nearest-neighbour. */
    private fun drawQrSquare(g: Graphics2D, img: java.awt.image.BufferedImage, wx: Int, wy: Int, side: Int) {
        g.color = Color.WHITE; g.fillRect(wx, wy, side, side)
        val n = img.width; val q = side * n / (n + 6); val o = (side - q) / 2
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
        g.drawImage(img, wx + o, wy + o, q, q, null)
    }

    /** Caption centred on [cx], at 27 px shrinking to 14 px (bounded by the font size), clamped to [minX, maxX]. Returns its box. */
    private fun drawCaption(g: Graphics2D, text: String, cx: Int, baseline: Int, minX: Int, maxX: Int, px: (Int) -> Int, draw: Boolean = true): java.awt.Rectangle {
        g.font = Booth.mono(Font.BOLD, px(27).toFloat())
        while (g.font.size > px(14) && g.fontMetrics.stringWidth(text) > maxX - minX) g.font = g.font.deriveFont(g.font.size2D - 1f)
        val w = g.fontMetrics.stringWidth(text)
        val x = (cx - w / 2).coerceAtMost(maxX - w).coerceAtLeast(minX)
        if (draw) { g.color = Booth.TEXT; g.drawString(text, x, baseline) }
        return java.awt.Rectangle(x, baseline - g.fontMetrics.ascent, w, g.fontMetrics.ascent + g.fontMetrics.descent)
    }

    /** QR at the right of the arena island, caption above it, both inside the island (review r6: "SCAN YOUR PI" was cut).
     *  Returns the left edge of the block (caption or QR) so centred text can keep clear of it; [draw] false only measures. */
    private fun drawQr(g: Graphics2D, ax: Int, ay: Int, aw: Int, ah: Int, px: (Int) -> Int, draw: Boolean = true): Int {
        val img = qr ?: return ax + aw
        val capH = capHeight(g, px)
        val side = (ah - px(10) - capH - px(14)).coerceAtLeast(px(120))   // as big as the island allows: a phone reads it from a step away
        val wx = ax + aw - px(16) - side; val wy = ay + ah - px(14) - side
        if (draw) drawQrSquare(g, img, wx, wy, side)
        val cap = drawCaption(g, qrCaption, wx + side / 2, wy - px(8) - g.fontMetrics.descent, ax + aw / 2, ax + aw - px(16), px, draw)
        return minOf(wx, cap.x)
    }

    private fun capHeightOf(g: Graphics2D): Int { val fm = g.fontMetrics; return (fm.ascent * 0.72).toInt() }

    /** Cuts [text] at the end with an ellipsis until it fits [w] (bounded by its length; 07.12: never loop on the cut string). */
    private fun ellipsize(g: Graphics2D, text: String, w: Int): String {
        if (g.fontMetrics.stringWidth(text) <= w) return text
        var s = text
        while (s.isNotEmpty() && g.fontMetrics.stringWidth(s.trimEnd() + "…") > w) s = s.dropLast(1)
        return s.trimEnd() + "…"
    }

    /** Shrinks the current font by 1 px steps down to [min] until [text] fits [w]; then the caller may still ellipsize. */
    private fun shrinkTo(g: Graphics2D, text: String, w: Int, min: Float) {
        while (g.font.size2D - 1f >= min && g.fontMetrics.stringWidth(text) > w) g.font = g.font.deriveFont(g.font.size2D - 1f)
    }

    /** The 6-s result card: left 60 % the card (tag, outcome, the winning line in a gold band, Junie's sentence, the score),
     *  right 40 % the QR. One scale factor k shrinks the whole stack until it fits the island (bounded: k ≥ 0.5). */
    private fun paintCard(g: Graphics2D, c: ResultCard, ax: Int, ay: Int, aw: Int, ah: Int, alpha: Double, px: (Int) -> Int) {
        val texts = ArrayList<Pair<String, java.awt.Rectangle>>()
        val split = ax + (aw * 0.6).toInt()
        val cx = ax + px(16); val cy = ay + px(16); val cw = split - px(8) - cx; val chh = ah - px(32)
        val padX = px(28); val padY = px(18)
        val iw = cw - 2 * padX; val ih = chh - 2 * padY
        g.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha.toFloat().coerceIn(0f, 1f))
        g.color = Booth.ISLAND; g.fillRoundRect(cx, cy, cw, chh, px(16), px(16))
        g.color = Booth.GOLD; g.stroke = BasicStroke(maxOf(2f, px(2).toFloat())); g.drawRoundRect(cx, cy, cw, chh, px(16), px(16))

        // rows: [tag + outcome] [code band] [sentence ≤ 2 lines] [score]; measure at k, step k down until the stack fits
        class Rows(val k: Double, val tagF: Font, val outF: Font, val outBelow: Boolean, val codeF: Font, val code: String, val sentF: Font, val sent: List<String>, val tailF: Font, val tail: String, val gap: Int, val bandPad: Int, val headGap: Int, val h: Int)
        fun measure(k: Double, maxSentLines: Int): Rows {
            fun f(v: Int) = Booth.mono(Font.BOLD, (px(v) * k).toFloat())
            g.font = f(96); shrinkTo(g, c.tag, iw, (px(40) * k).toFloat()); val tagF = g.font; val tagCap = capHeightOf(g); val tagW = g.fontMetrics.stringWidth(c.tag)
            g.font = f(36); val outF = g.font; val outW = g.fontMetrics.stringWidth(c.outcome); val outCap = capHeightOf(g)
            val gap = (px(14) * k).toInt()
            val outBelow = tagW + px(24) + outW > iw
            g.font = f(30); val bandPad = (px(12) * k).toInt(); shrinkTo(g, c.line, iw - 2 * bandPad, (px(18) * k).toFloat())
            val codeF = g.font; val code = ellipsize(g, c.line, iw - 2 * bandPad); val codeCap = capHeightOf(g)
            g.font = f(27); val sentF = g.font
            var sent = if (c.sentence.isBlank()) emptyList() else wrap(g, c.sentence, iw)
            if (sent.size > maxSentLines) sent = sent.take(maxSentLines - 1) + ellipsize(g, sent.drop(maxSentLines - 1).joinToString(" "), iw)
            val sentLine = (g.fontMetrics.height * 1.0).toInt(); val sentCap = capHeightOf(g)
            g.font = f(27); val tailF = g.font; val tail = ellipsize(g, c.tail, iw); val tailCap = capHeightOf(g)
            // under the tag row: room for its descent, so the band never touches the 96-px tag
            val headGap = maxOf(gap + px(4), g.getFontMetrics(if (outBelow) outF else tagF).descent)
            var h = tagCap + (if (outBelow) gap + outCap else 0) + headGap + codeCap + 2 * bandPad + gap + px(4)
            if (sent.isNotEmpty()) h += sentCap + (sent.size - 1) * sentLine + gap + px(4)
            h += tailCap + px(6)   // descenders of the last row
            return Rows(k, tagF, outF, outBelow, codeF, code, sentF, sent, tailF, tail, gap, bandPad, headGap, h)
        }
        var k = 1.0; var rows = measure(k, 2)
        while (rows.h > ih && k > 0.5) { k -= 0.05; rows = measure(k, 2) }
        if (rows.h > ih) { rows = measure(1.0, 1); k = 1.0; while (rows.h > ih && k > 0.5) { k -= 0.05; rows = measure(k, 1) } }

        fun box(text: String, x: Int, base: Int) { val fm = g.fontMetrics; texts += text to java.awt.Rectangle(x, base - capHeightOf(g), fm.stringWidth(text), capHeightOf(g) + fm.descent) }
        val x0 = cx + padX
        var y = cy + padY + ((ih - rows.h) / 2).coerceAtLeast(0)
        g.font = rows.tagF; g.color = Booth.GOLD; y += capHeightOf(g)
        g.drawString(c.tag, x0, y); box(c.tag, x0, y)
        val tagW = g.fontMetrics.stringWidth(c.tag)
        g.font = rows.outF; g.color = Booth.TEXT
        if (rows.outBelow) { y += rows.gap + capHeightOf(g); val o = ellipsize(g, c.outcome, iw); g.drawString(o, x0, y); box(o, x0, y) }
        else { g.drawString(c.outcome, x0 + tagW + px(24), y); box(c.outcome, x0 + tagW + px(24), y) }
        // the winning line itself, in a gold band
        y += rows.headGap
        g.font = rows.codeF
        val bandH = capHeightOf(g) + 2 * rows.bandPad
        g.color = Color(0x3A3220); g.fillRoundRect(x0, y, iw, bandH, px(10), px(10))
        g.color = Booth.GOLD; g.fillRect(x0, y, px(6), bandH)
        g.color = Booth.TEXT; val cb = y + rows.bandPad + capHeightOf(g)
        g.drawString(rows.code, x0 + rows.bandPad, cb); box(rows.code, x0 + rows.bandPad, cb)
        y += bandH + rows.gap + px(4)
        if (rows.sent.isNotEmpty()) {
            g.font = rows.sentF; g.color = Booth.TEXT; y += capHeightOf(g)
            rows.sent.forEachIndexed { n, l -> val b = y + n * g.fontMetrics.height; g.drawString(l, x0, b); box(l, x0, b) }
            y += (rows.sent.size - 1) * g.fontMetrics.height + rows.gap + px(4)
        }
        g.font = rows.tailF; g.color = Booth.MUTED; y += capHeightOf(g)
        g.drawString(rows.tail, x0, y); box(rows.tail, x0, y)

        // right 40 %: the QR, as big as fits, caption above it
        var qrBox: java.awt.Rectangle? = null
        qr?.let { img ->
            val rx = split + px(8); val rw = ax + aw - px(16) - rx
            val capH = capHeight(g, px)
            val side = minOf(rw, ah - px(10) - capH - px(14)).coerceAtLeast(px(80))
            val wx = rx + (rw - side) / 2; val wy = ay + ah - px(14) - side
            drawQrSquare(g, img, wx, wy, side)
            qrBox = java.awt.Rectangle(wx, wy, side, side)
            val cap = drawCaption(g, qrCaption, wx + side / 2, wy - px(8) - Booth.mono(Font.BOLD, px(27).toFloat()).let { f -> g.getFontMetrics(f).descent }, rx, rx + rw, px)
            texts += qrCaption to cap
        }
        g.composite = AlphaComposite.SrcOver
        lastCardLayout = CardLayout(java.awt.Rectangle(ax, ay, aw, ah), java.awt.Rectangle(cx, cy, cw, chh), qrBox, texts)
    }

    /** Left edge of the corner card, measured the same way [paintCorner] lays it out. */
    private fun cornerLeft(g: Graphics2D, ax: Int, aw: Int, ah: Int, titleRight: Int, px: (Int) -> Int): Int {
        val right = ax + aw - px(16); val capH = capHeight(g, px)
        val side = if (qr == null) 0 else (ah - px(32) - px(12) - capH - px(12)).coerceAtLeast(px(80))
        val qrLeft = right - px(12) - side
        val textW = minOf(px(340), qrLeft - px(20) - maxOf(titleRight + px(28), ax + aw / 2) - px(20))
        return if (textW >= px(150)) qrLeft - px(20) - textW - px(20) else qrLeft - px(12)
    }

    /** Ready screen, 10 s: the card shrinks into the top-right corner (tag, outcome, score next to the QR), clear of the title. */
    private fun paintCorner(g: Graphics2D, c: ResultCard, ax: Int, ay: Int, aw: Int, ah: Int, titleRight: Int, px: (Int) -> Int) {
        val img = qr
        val texts = ArrayList<Pair<String, java.awt.Rectangle>>()
        val right = ax + aw - px(16); val top = ay + px(16); val bottom = ay + ah - px(16)
        val capH = capHeight(g, px)
        val side = if (img == null) 0 else (bottom - top - px(12) - capH - px(12)).coerceAtLeast(px(80))
        val qrLeft = right - px(12) - side
        val minLeft = maxOf(titleRight + px(28), ax + aw / 2)
        val textW = minOf(px(340), qrLeft - px(20) - minLeft - px(20))
        val left = if (textW >= px(150)) qrLeft - px(20) - textW - px(20) else qrLeft - px(12)
        // shrink in: the rectangle travels from the whole island to the corner in 0.3 s, then the contents fade in
        val k = min(1.0, bannerAge / 18.0); val e = 1 - (1 - k) * (1 - k) * (1 - k)
        fun lerp(a: Int, b: Int) = (a + (b - a) * e).toInt()
        val rx = lerp(ax + px(16), left); val ry = top; val rw = lerp(aw - px(32), right - left); val rh = bottom - top
        // while it travels only the gold rule moves (08.12 run: a filled box covered BEAT <NAME> for the first frames of the ready screen)
        if (e >= 1.0) { g.color = Booth.ISLAND2; g.fillRoundRect(rx, ry, rw, rh, px(16), px(16)) }
        g.color = Booth.GOLD; g.stroke = BasicStroke(maxOf(2f, px(2).toFloat())); g.drawRoundRect(rx, ry, rw, rh, px(16), px(16))
        val a = ((bannerAge - 12) / 12.0).coerceIn(0.0, 1.0)
        g.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a.toFloat())
        var qrBox: java.awt.Rectangle? = null
        if (img != null) {
            val wy = bottom - px(12) - side
            drawQrSquare(g, img, qrLeft, wy, side); qrBox = java.awt.Rectangle(qrLeft, wy, side, side)
            // the tag stands beside the QR here, so the caption is the call to action alone, kept over the QR (no overlap with the tag)
            val cap = if (textW >= px(150)) "TAKE YOUR CARD" else qrCaption
            texts += cap to drawCaption(g, cap, qrLeft + side / 2, wy - px(8) - g.getFontMetrics(Booth.mono(Font.BOLD, px(27).toFloat())).descent, qrLeft, right - px(4), px)
        }
        if (textW >= px(150)) {
            val tx = left + px(20); var y = top + px(20); var prevDesc = 0
            fun row(text: String, size: Int, min: Int, col: Color, gapBefore: Int) {
                g.font = Booth.mono(Font.BOLD, px(size).toFloat()); shrinkTo(g, text, textW, px(min).toFloat())
                val t = ellipsize(g, text, textW); val cap = capHeightOf(g)
                val gap = maxOf(gapBefore, prevDesc + px(4))   // never into the row above's descent
                if (y + gap + cap + g.fontMetrics.descent > bottom - px(12)) return
                y += gap + cap; prevDesc = g.fontMetrics.descent; g.color = col; g.drawString(t, tx, y)
                texts += t to java.awt.Rectangle(tx, y - cap, g.fontMetrics.stringWidth(t), cap + g.fontMetrics.descent)
            }
            row(c.tag, 64, 28, Booth.GOLD, 0)
            row(c.outcome, 28, 16, Booth.TEXT, px(16))
            // the score wraps at its " · " joints rather than losing its seconds to an ellipsis
            g.font = Booth.mono(Font.BOLD, px(22).toFloat())
            val parts = c.tail.split(" · "); var cur = ""; var first = true
            for (part in parts) {
                val tryLine = if (cur.isEmpty()) part else "$cur · $part"
                if (cur.isNotEmpty() && g.fontMetrics.stringWidth(tryLine) > textW) { row(cur, 22, 16, Booth.MUTED, if (first) px(14) else px(10)); first = false; cur = part; g.font = Booth.mono(Font.BOLD, px(22).toFloat()) } else cur = tryLine
            }
            if (cur.isNotEmpty()) row(cur, 22, 16, Booth.MUTED, if (first) px(14) else px(10))
        }
        g.composite = AlphaComposite.SrcOver
        lastCardLayout = CardLayout(java.awt.Rectangle(ax, ay, aw, ah), java.awt.Rectangle(left, top, right - left, bottom - top), qrBox, texts, keepRightOf = titleRight)
    }

    private fun stepFx() {
        frame++
        shake *= 0.82; flash *= 0.88; popFrames++; bannerAge++
        val t = ticks.getOrNull(i)
        if (t != null) { trailA = max(t.ahp.toDouble(), trailA - 1.6); trailB = max(t.bhp.toDouble(), trailB - 1.6) }
        val it = sparks.iterator()
        while (it.hasNext()) { val s = it.next(); s.x += s.vx; s.y += s.vy; s.vy += 0.6; s.vx *= 0.96; s.life--; if (s.life <= 0) it.remove() }
        if (shake > 0.3 || flash > 0.02 || sparks.isNotEmpty() || popFrames < 20 || bannerAge < 60 || (t != null && i >= 150)) repaint()
    }

    /** The word for what really happened this tick, with the damage (review r4: BLOCK / WHIFF / PARRY / HIT −10, no generic HIT). */
    private fun eventWord(t: Tick): Pair<String, Color>? {
        fun col(side: Char) = if (side == '0') Booth.GOLD else Booth.CORAL
        fun dmg(side: Char) = t.events.firstOrNull { it.startsWith("$side:hit") }?.removePrefix("$side:hit")?.toIntOrNull()
        for (side in "01") if ("$side:counter" in t.events) return "COUNTER −${dmg(side) ?: ""}".trimEnd('−', ' ') to col(side)
        for (side in "01") if (t.events.any { it.startsWith("$side:parry") }) {   // side blocked; the other side's blow was cut
            val att = if (side == '0') '1' else '0'
            return "BLOCKED${dmg(att)?.let { " −$it" } ?: ""}" to col(side)
        }
        for (side in "01") if ("$side:dodged" in t.events) return "DODGED" to col(side)
        for (side in "01") if ("$side:guardbreak" in t.events) return "GUARD BREAK" to col(if (side == '0') '1' else '0')
        for (side in "01") dmg(side)?.let { return "HIT −$it" to col(side) }
        for (side in "01") if ("$side:whiff" in t.events) return "WHIFF" to Booth.MUTED
        for (side in "01") if ("$side:miss" in t.events) return "MISS" to Booth.MUTED
        if (t.events.any { it.endsWith(":stalling") }) return "STALLING" to Booth.MUTED
        return null
    }

    override fun paintComponent(g0: Graphics) {
        val g = g0.create() as Graphics2D
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.color = Booth.STAGE; g.fillRect(0, 0, width, height)
        val s = (width / 1920.0).coerceIn(0.5, 2.0)        // laid out for a 1920 px wide screen
        fun px(v: Int) = (v * s).toInt()
        fun center(text: String, y: Int) = g.drawString(text, width / 2 - g.fontMetrics.stringWidth(text) / 2, y)
        choice?.let { paintChoice(g, it, ::px); g.dispose(); return }
        val t = ticks.getOrNull(i)
        val ht = if (attractText != null) null else t   // the idle replay must not lend its hp and clock to the header (review r6: DOT over the old fight's 42/120 at 16.0)
        val pad = px(24)

        // header: names, sub-lines, boxed timer, mirrored hp bars with a white damage trail
        val hpA = ht?.ahp ?: restHpA; val hpB = ht?.bhp ?: 150   // between fights a tired champion's bar already shows what it starts on (review r5: TIRED −8 HP over a full bar)
        g.font = Booth.mono(Font.BOLD, px(56).toFloat()); g.color = Booth.GOLD
        g.drawString("♛ $champLabel", pad, px(64))
        g.font = Booth.mono(Font.BOLD, px(20).toFloat()); g.color = Booth.MUTED
        if (winnerSide == 1) { g.color = Booth.GOLD; g.drawString("$winnerWord · $champSub", pad, px(96)) } else g.drawString(champSub, pad, px(96))
        g.font = Booth.mono(Font.BOLD, px(56).toFloat()); g.color = Booth.CORAL
        g.drawString(challLabel, width - pad - g.fontMetrics.stringWidth(challLabel), px(64))
        g.font = Booth.mono(Font.BOLD, px(20).toFloat()); g.color = Booth.MUTED
        val maxW = width / 2 - px(140) - pad                                   // never run under the timer box
        // cut the sentence itself, then add the ellipsis (07.12: cutting the already-ellipsised string looped forever and froze the IDE)
        var body = challSub.trim('"'); var q = challSub
        while (body.length > 4 && g.fontMetrics.stringWidth(q) > maxW) { body = body.dropLast(1).trimEnd(' ', '.', ','); q = "\"$body…\"" }
        if (winnerSide == 2) { q = winnerWord; g.color = Booth.CORAL }
        g.drawString(q, width - pad - g.fontMetrics.stringWidth(q), px(96))
        val late = t != null && i >= 150 && banner.isEmpty() && attractText == null
        val pulse = if (late) 1.0 + 0.06 * Math.sin(frame / 3.0) else 1.0
        val boxW = px(200); val boxX = width / 2 - boxW / 2
        g.color = if (late) Color(0x3E2226) else Booth.ISLAND
        g.fill(RoundRectangle2D.Double(boxX.toDouble(), px(8).toDouble(), boxW.toDouble(), px(120).toDouble(), px(20).toDouble(), px(20).toDouble()))
        val secs = if (ht == null) "20.0" else String.format("%.1f", maxOf(0.0, 20.0 - (i + 1) / 10.0))   // counts down (review r3)
        g.font = Booth.mono(Font.BOLD, (px(72) * pulse).toFloat()); g.color = if (late) Booth.CORAL else Booth.TEXT
        center(secs, px(86))
        g.font = Booth.mono(Font.PLAIN, px(16).toFloat()); g.color = Booth.DIM
        center("OF 20 S", px(116))
        val barY = px(112); val barH = px(30); val barW = boxX - pad - px(80)
        val rightBarX = boxX + boxW + px(80)
        g.color = Booth.ISLAND2; g.fillRect(pad, barY, barW, barH); g.fillRect(rightBarX, barY, barW, barH)
        val ta = (barW * min(if (ht == null) hpA.toDouble() else trailA, 150.0) / 150).toInt(); val tb = (barW * min(if (ht == null) hpB.toDouble() else trailB, 150.0) / 150).toInt()
        g.color = Color(255, 255, 255, 200); g.fillRect(pad + barW - ta, barY, ta, barH); g.fillRect(rightBarX, barY, tb, barH)
        g.color = Booth.GOLD; val wa = barW * hpA / 150; g.fillRect(pad + barW - wa, barY, wa, barH)   // drains toward the outside
        g.color = Booth.CORAL; val wb = barW * hpB / 150; g.fillRect(rightBarX, barY, wb, barH)
        g.font = Booth.mono(Font.BOLD, px(30).toFloat())
        g.color = Booth.GOLD; g.drawString("$hpA", boxX - px(70), barY + px(26))
        g.color = Booth.CORAL; g.drawString("$hpB", boxX + boxW + px(14), barY + px(26))

        // the arena island, shaken on hits (the editors below never shake)
        val dx = ((Math.random() - 0.5) * 2 * shake * s).toInt(); val dy = ((Math.random() - 0.5) * 2 * shake * s).toInt()
        g.translate(dx, dy)
        val ax = pad; val ay = px(160); val aw = width - 2 * pad; val ah = height - ay - pad
        g.color = Booth.ISLAND
        g.fill(RoundRectangle2D.Double(ax.toDouble(), ay.toDouble(), aw.toDouble(), ah.toDouble(), px(20).toDouble(), px(20).toDouble()))
        val floorY = ay + ah - px(70)
        if (!(cardOnResult && (t == null || banner.isNotEmpty()))) { g.color = Booth.ISLAND2; g.stroke = BasicStroke(px(4).toFloat()); g.drawLine(ax + px(40), floorY, ax + aw - px(40), floorY) }

        if (t == null || banner.isNotEmpty()) {   // attract / result state (the header above keeps the final hp)
            val rise = min(1.0, bannerAge / 24.0)
            val ease = 1 - (1 - rise) * (1 - rise) * (1 - rise)
            val c = card
            if (c != null && cornerAt == 0L) {   // the 6-s result: the champion card replaces the island content (review r6 §14)
                paintCard(g, c, ax, ay, aw, ah, ease, ::px)
                drawFlash(g, ax, ay, aw, ah)
                g.dispose(); return
            }
            g.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, ease.toFloat().coerceIn(0f, 1f))
            g.font = Booth.mono(Font.BOLD, (px(96) * (1.25 - 0.25 * ease)).toFloat()); g.color = bannerColor
            center(banner, ay + ah / 2 - (if (bannerLine.isEmpty()) 0 else px(40)))
            val bw = g.fontMetrics.stringWidth(banner)
            if (bannerKeys) drawKeys(g, banner, ay + ah / 2, ::px)
            val titleRight = width / 2 + bw / 2 + (if (bannerKeys) px(48) + px(116) else 0)
            // with the QR (or the corner card) on the right, the centred sub-line keeps clear of it on both sides (r4 prep: STANDOFF text ran under the QR)
            val rightLeft = if (c != null) cornerLeft(g, ax, aw, ah, titleRight, ::px) else drawQr(g, ax, ay, aw, ah, ::px, draw = false)
            val subW = if (rightLeft < ax + aw) 2 * (rightLeft - px(24) - width / 2) else aw - px(48)
            subFont(g, sub, subW, px(38), px(22)); g.color = Booth.MUTED
            center(sub, ay + ah / 2 + px(if (bannerLine.isEmpty()) 64 else 10))
            if (bannerLine.isNotEmpty()) {   // the winning line of code lifts out of the editor into the banner
                g.font = Booth.mono(Font.BOLD, px(40).toFloat())
                val lw = g.fontMetrics.stringWidth(bannerLine) + px(48)
                val ly = ay + ah - px(30) - (px(60) * ease).toInt()
                g.color = Color(0x3E2226); g.fillRoundRect(width / 2 - lw / 2, ly - px(52), lw, px(70), px(14), px(14))
                g.color = bannerColor; g.stroke = BasicStroke(px(3).toFloat()); g.drawRoundRect(width / 2 - lw / 2, ly - px(52), lw, px(70), px(14), px(14))
                g.color = Booth.TEXT; center(bannerLine, ly)
            }
            g.composite = AlphaComposite.SrcOver
            if (c != null) paintCorner(g, c, ax, ay, aw, ah, titleRight, ::px) else drawQr(g, ax, ay, aw, ah, ::px)
            drawFlash(g, ax, ay, aw, ah)
            g.dispose(); return
        }
        val block = px(120); val inner = aw - px(80) - block
        fun xOf(x: Double) = ax + px(40) + (x / 10.0 * inner).toInt()
        val xa = xOf(t.ax); val xb = xOf(t.bx).coerceAtLeast(xa + block + px(8))
        lastXa = xa; lastXb = xb; lastFloor = floorY; lastBlock = block
        // while an event word is up, both action labels come from the tick it belongs to (review r5: DODGED over ATTACK/ATTACK,
        // because the word stays one tick longer than its actions)
        val popOn = pop != null && popFrames < 24 && i - popTick in 0..1 && attractText == null
        val acts = if (popOn) ticks.getOrNull(popTick) ?: t else t
        fighter(g, xa, floorY - block, block, Booth.GOLD, acts.aact, left = true, s = s)
        fighter(g, xb, floorY - block, block, Booth.CORAL, acts.bact, left = false, s = s)
        // hp lost with no blow landed = the stall rule bleeding a bot that has not swung: say so under that bot (review r4)
        ticks.getOrNull(i - 1)?.let { prev ->
            g.font = Booth.mono(Font.BOLD, px(26).toFloat()); g.color = Booth.MUTED
            val la = prev.ahp - t.ahp; val lb = prev.bhp - t.bhp
            if (la > 0 && t.events.none { it.startsWith("1:hit") }) g.drawString("STALL −$la", xa, floorY - block - px(14))
            if (lb > 0 && t.events.none { it.startsWith("0:hit") }) g.drawString("STALL −$lb", xb, floorY - block - px(14))
        }

        // sparks
        for (sp in sparks) {
            g.color = Color(sp.c.red, sp.c.green, sp.c.blue, (255 * min(1.0, sp.life / 20.0)).toInt())
            val r = max(2, (6 * s * sp.life / 30.0).toInt())
            g.fillOval(sp.x.toInt() - r, sp.y.toInt() - r, 2 * r, 2 * r)
        }
        // event word: punches in big, settles, fades
        val p = pop
        if (p != null && popFrames < 24 && i - popTick in 0..1 && attractText == null) {   // 0.4 s: an old HIT must not hang over the next ticks' SHIELD/SHIELD (review r3)   // no event words under the idle title: they read as clutter
            val k = min(1.0, popFrames / 8.0)
            val scale = 1.7 - 0.7 * (1 - (1 - k) * (1 - k))
            val alpha = if (popFrames < 16) 1f else (1f - (popFrames - 16) / 8f).coerceIn(0f, 1f)
            g.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha)
            val wy = floorY - block - px(24)
            // never over the hp bars: in the real IDE frame (-Daor.frame=ide) the arena is lower and PARRY covered the hp numbers (08.12 run30)
            val room = (wy - px(150)).coerceAtLeast(px(48))   // up to just under the hp bars (barY 112 + barH 30), never smaller than 48 px
            g.font = Booth.mono(Font.BOLD, (px(76) * scale).toFloat())
            if (g.fontMetrics.ascent > room) g.font = g.font.deriveFont(g.font.size2D * room / g.fontMetrics.ascent)
            val wx = (xa + block + xb) / 2 - g.fontMetrics.stringWidth(p.first) / 2
            val r0 = g.transform
            g.rotate(Math.toRadians(-3.0), wx.toDouble(), wy.toDouble())
            g.color = Color(0, 0, 0, 220); g.drawString(p.first, wx + px(6), wy + px(6))
            g.color = p.second; g.drawString(p.first, wx, wy)
            g.transform = r0
            g.composite = AlphaComposite.SrcOver
        }
        // what fired, under the track, in each fighter's colour
        g.font = Booth.mono(Font.BOLD, px(24).toFloat())
        g.color = Booth.GOLD; g.drawString("fired: line ${acts.aLine?.substringBefore(':') ?: "–"} · ${acts.aact}", ax + px(40), floorY + px(44))
        val fb = "fired: line ${acts.bLine?.substringBefore(':') ?: "–"} · ${acts.bact}"
        g.color = Booth.CORAL; g.drawString(fb, ax + aw - px(40) - g.fontMetrics.stringWidth(fb), floorY + px(44))

        attractText?.let { (a, b) ->
            g.color = Color(14, 15, 19, 190); g.fillRect(ax, ay, aw, ah)
            g.color = Color(14, 15, 19, 245); g.fillRect(ax, ay + ah / 2 - px(110), aw, px(190))   // solid band: the title never sits on the replay
            val beat = 1.0 + 0.04 * Math.sin(frame / 6.0)
            g.font = Booth.mono(Font.BOLD, (px(96) * beat).toFloat()); g.color = Booth.TEXT
            center(a, ay + ah / 2)
            drawKeys(g, a, ay + ah / 2, ::px)   // the idle screen says the same as the ready screen: two keys either side
            val ql = drawQr(g, ax, ay, aw, ah, ::px, draw = false)
            subFont(g, b, if (ql < ax + aw) 2 * (ql - px(24) - width / 2) else aw - px(48), px(38), px(26)); g.color = Booth.MUTED
            center(b, ay + ah / 2 + px(64))
            drawQr(g, ax, ay, aw, ah, ::px)   // the last pick stays scannable on the idle screen too (review r6: 06_ready had no QR)
        }
        drawFlash(g, ax, ay, aw, ah)
        g.dispose()
    }

    /** The two keys, big, either side of the title: the one instruction a passer-by needs (review r3, 2-m test). */
    private fun drawKeys(g: Graphics2D, title: String, baseline: Int, px: (Int) -> Int) {
        val bw = g.fontMetrics.stringWidth(title); val key = px(110); val ky = baseline - g.fontMetrics.ascent / 2 - key / 2 - px(6)
        for ((k, kx) in listOf("A" to width / 2 - bw / 2 - key - px(48), "B" to width / 2 + bw / 2 + px(48))) {
            g.color = if (k == "A") Booth.A_KEY else Booth.B_KEY; g.fillRoundRect(kx - px(6), ky - px(6), key + px(12), key + px(12), px(18), px(18))
            g.color = Booth.TEXT; g.fillRoundRect(kx, ky, key, key, px(14), px(14))
            val f0 = g.font; g.font = Booth.mono(Font.BOLD, px(84).toFloat()); g.color = Booth.STAGE
            g.drawString(k, kx + key / 2 - g.fontMetrics.stringWidth(k) / 2, ky + key - px(24)); g.font = f0
        }
    }

    /** Sub-lines as big as fit: 38 px (≈ 27 px cap height, readable at 2 m) down to 26 px for long ones. */
    private fun subFont(g: Graphics2D, text: String, maxW: Int, big: Int, small: Int) {
        var size = big
        do { g.font = Booth.mono(Font.BOLD, size.toFloat()); size -= 2 } while (size >= small && g.fontMetrics.stringWidth(text) > maxW)
    }

    private fun drawFlash(g: Graphics2D, x: Int, y: Int, w: Int, h: Int) {
        if (flash < 0.02) return
        g.color = Color(255, 255, 255, (230 * flash).toInt().coerceIn(0, 255)); g.fillRect(x, y, w, h)
    }

    private fun fighter(g: Graphics2D, x: Int, y: Int, size: Int, c: Color, act: String, left: Boolean, s: Double) {
        // soft glow: a few widening translucent rings
        for (k in 3 downTo 1) {
            val grow = (k * 9 * s).toInt()
            g.color = Color(c.red, c.green, c.blue, 22)
            g.fill(RoundRectangle2D.Double((x - grow).toDouble(), (y - grow).toDouble(), (size + 2 * grow).toDouble(), (size + 2 * grow).toDouble(), 24 * s, 24 * s))
        }
        g.color = if (act == "dodge") Color(c.red, c.green, c.blue, 120) else c
        val lean = when (act) { "attack" -> if (left) 10 else -10; "retreat" -> if (left) -8 else 8; else -> 0 }
        g.fill(RoundRectangle2D.Double((x + lean * s), y.toDouble(), size.toDouble(), size.toDouble(), 14 * s, 14 * s))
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
