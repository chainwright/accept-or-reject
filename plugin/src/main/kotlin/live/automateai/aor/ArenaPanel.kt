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
 * the event word popping between them, and "fired: line N · action · WHO" under each fighter.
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
    /** when the current tick came in: positions glide from the last tick to this one over its 100 ms (no 10-Hz jumps) */
    private var tickAt = 0L
    /** a KO holds the fallen pose 0.9 s before the result, while the champion's crown rolls away (review r8 WOW: the KO is the thumbnail) */
    private var koAt = 0L
    private val KO_MS = 900L
    /** a title on points (no KO): the same 0.9-s beat, the crown lifts off the standing champion and lands on the challenger */
    private var passAt = 0L
    private data class Spark(var x: Double, var y: Double, var vx: Double, var vy: Double, var life: Int, val c: Color)
    private val sparks = ArrayList<Spark>()
    private var lastXa = 0; private var lastXb = 0; private var lastFloor = 0; private var lastBlock = 0; private var lastSc = 1.0
    /** the challenger's jersey during the fight: the change the visitor accepted ("A" or "B"), then their tag */
    var challJersey = "?"
    /** Top centre of a fighter (0 champion, 1 challenger) in this panel's coordinates while a fight is on screen, else null (Beams). */
    fun fighterAnchor(side: Int): java.awt.Point? {
        if (ticks.getOrNull(i) == null || banner.isNotEmpty() || replay != null || lastBlock == 0) return null
        return java.awt.Point((if (side == 0) lastXa else lastXb) + lastBlock / 2, lastFloor - (Brawler.chestY(side == 0) * lastSc).toInt())
    }
    fun scaleNow(): Float = (width / 1834f).coerceIn(0.5f, 1.5f)
    private val fx = Timer(16) { stepFx() }.apply { start() }

    init { preferredSize = Dimension(1200, 430); isOpaque = true; background = Booth.STAGE }

    val bannerText get() = banner
    /** the words under the banner as they are now (the ready test reads them) */
    val subText get() = sub

    /** The 10-s choice drawn in the arena band (review r2: no separate dialog; the code below shows Junie's two hunks). */
    class Choice(val name: String, val whyA: String, val whyB: String, val sub: String, var left: Int, var picked: Int = 0,
                 /** READ THE CHAMP (review r9 P0 "the pick is a guess"): the champion's habit, gold, instead of the generic head;
                  *  and what each option does in that moment, above its sentence. {who} is the champion's name. */
                 val habit: String? = null, val tagA: String? = null, val tagB: String? = null,
                 val condA: String? = null, val condB: String? = null) {
        val habitLine get() = habit?.replace("{who}", name)
        fun tag(k: Int) = (if (k == 0) tagA else tagB)?.replace("{who}", name)
        /** r10b: (ACTION, condition) when the two options wait for different things: "DODGE" / "WHEN KAI CAN HIT" */
        fun cond(k: Int): Pair<String, String>? = (if (k == 0) condA else condB)?.replace("{who}", name)?.split('|')
            ?.takeIf { it.size == 2 && it.all(String::isNotBlank) }?.let { (c, act) -> "YOU $act" to if (c.startsWith("ANY TIME")) c else "WHEN $c" }
        /** r10c 03 ADV-03-4: when both tags wait for the same moment ("WHEN KAI SWINGS: YOU DODGE" / "…: YOU STEP IN"), the moment is
         *  the gold headline already, so each card's hero is the bare move ("YOU DODGE"); null when the moments differ or a tag is missing */
        fun move(k: Int): String? {
            val a = tag(0)?.split(": ", limit = 2) ?: return null; val b = tag(1)?.split(": ", limit = 2) ?: return null
            if (a.size != 2 || b.size != 2 || a[0] != b[0] || a[1] == b[1]) return null
            return if (k == 0) a[1] else b[1]
        }
    }
    var choice: Choice? = null
        set(v) { field = v; if (v != null) { timer?.stop(); stopReplay(); banner = "" }; repaint() }

    private fun paintChoice(g: Graphics2D, c: Choice, px: (Int) -> Int) {
        val pad = px(24)
        // 10 countdown bars and the big number
        val numW = px(220); val gap = px(10); val bw = (width - 2 * pad - numW - 9 * gap) / 10
        val lit = (c.left + 9) / 10
        for (k in 0 until 10) { g.color = if (k < lit) Booth.TEXT else Booth.ISLAND2; g.fillRect(pad + k * (bw + gap), px(14), bw, px(14)) }
        val n = "$lit"
        g.font = Booth.mono(Font.BOLD, px(170).toFloat()); g.color = if (c.left <= 30) Booth.CORAL else Booth.TEXT
        g.drawString(n, width - pad - g.fontMetrics.stringWidth(n), px(160))
        // review r8 ADV-01-4: the game's name as the action. Who wrote the two changes, then "accept one"; the stake is in the sub-line
        val head = c.habitLine ?: if (c.sub.contains("Junie")) "JUNIE WROTE TWO CHANGES. ACCEPT ONE." else "TWO TESTED CHANGES. ACCEPT ONE."
        subFont(g, head, width - 2 * pad - numW - px(24), px(84), if (c.habitLine != null) px(26) else px(40)); g.color = if (c.habitLine != null) Booth.GOLD else Booth.TEXT
        g.drawString(head, pad, px(118))
        subFont(g, c.sub, width - 2 * pad - numW, px(36), px(24)); g.color = Booth.MUTED   // review r4: 24 px was too small for 2 m
        g.drawString(c.sub, pad + px(4), px(164))
        // two cards: keycap + the plain-English sentence; the picked one lights up, the other fades
        val top = px(192); val ch = height - top - px(16); val cw = (width - 2 * pad - px(24)) / 2
        for (k in 0..1) {
            val x = pad + k * (cw + px(24))
            val col = if (k == 0) Booth.A_KEY else Booth.B_KEY
            val faded = c.picked != 0 && c.picked != k + 1
            // the picked card is a bright field: everything on it turns dark (21.12 cold viewer: gold on mint could not be read)
            val ink = if (c.picked == k + 1) Booth.STAGE else null
            g.composite = java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, if (faded) 0.25f else 1f)
            g.color = if (c.picked == k + 1) col.brighter() else Booth.ISLAND; g.fillRoundRect(x, top, cw, ch, px(18), px(18))
            g.color = col; g.fillRect(x, top, px(10), ch)
            val key = px(120)
            g.color = Booth.TEXT; g.fillRoundRect(x + px(30), top + (ch - key) / 2, key, key, px(14), px(14))
            g.font = Booth.mono(Font.BOLD, px(96).toFloat()); g.color = Booth.STAGE
            val letter = if (k == 0) "A" else "B"
            g.drawString(letter, x + px(30) + key / 2 - g.fontMetrics.stringWidth(letter) / 2, top + (ch - key) / 2 + key - px(24))
            val tx = x + px(30) + key + px(28); val tw = x + cw - tx - px(24)
            // r10b (05 ADV-05-4, 03 ADV-03-5): when the two options wait for different things, that is what decides the fight; the
            // action and its condition are the hero text, the condition in the key's colour, the sentence small under them
            val cd = c.cond(k)
            val mv = if (cd == null) c.move(k) else null
            if (mv != null) {
                subFont(g, mv, tw, px(96), px(40)); g.color = Booth.GOLD
                val h1 = g.fontMetrics.ascent; val f1 = g.font
                g.font = Booth.mono(Font.PLAIN, px(28).toFloat())
                val sl = wrap(g, if (k == 0) c.whyA else c.whyB, tw).take(2)
                var y = top + (ch - (h1 + px(26) + sl.size * px(36))) / 2 + h1
                g.font = f1; g.color = ink ?: Booth.GOLD; g.drawString(mv, tx, y)
                y += px(26); g.font = Booth.mono(Font.PLAIN, px(28).toFloat()); g.color = ink ?: Booth.MUTED
                sl.forEach { y += px(36); g.drawString(it, tx, y - px(8)) }
                g.composite = java.awt.AlphaComposite.SrcOver
                continue
            }
            if (cd != null) {
                subFont(g, cd.first, tw, px(64), px(30)); g.color = Booth.GOLD
                val h1 = g.fontMetrics.ascent; val f1 = g.font
                subFont(g, cd.second, tw, px(48), px(24)); val f2 = g.font; val h2 = g.fontMetrics.ascent
                g.font = Booth.mono(Font.PLAIN, px(28).toFloat())
                val sl = wrap(g, if (k == 0) c.whyA else c.whyB, tw).take(2)
                val total = h1 + px(18) + h2 + px(26) + sl.size * px(36)
                var y = top + (ch - total) / 2 + h1
                g.font = f1; g.color = ink ?: Booth.GOLD; g.drawString(cd.first, tx, y)
                y += px(18) + h2; g.font = f2; g.color = ink ?: col.brighter(); g.drawString(cd.second, tx, y)
                y += px(26); g.font = Booth.mono(Font.PLAIN, px(28).toFloat()); g.color = ink ?: Booth.MUTED
                sl.forEach { y += px(36); g.drawString(it, tx, y - px(8)) }
                g.composite = java.awt.AlphaComposite.SrcOver
                continue
            }
            // the tag (what this option does when the champion shows its habit) sits above the sentence, gold like the habit
            val tag = c.tag(k)
            g.font = Booth.mono(Font.BOLD, px(38).toFloat())
            val lines = wrap(g, if (k == 0) c.whyA else c.whyB, tw).take(if (tag != null) 2 else 3)
            val tagH = if (tag != null) px(44) else 0
            val y0 = top + ch / 2 - (lines.size * px(50) + tagH) / 2 + px(36) + tagH   // tag + lines centred on the keycap
            if (tag != null) {
                subFont(g, tag, tw, px(30), px(20)); g.color = ink ?: Booth.GOLD
                g.drawString(tag, tx, y0 - tagH)
                g.font = Booth.mono(Font.BOLD, px(38).toFloat())
            }
            g.color = ink ?: Booth.TEXT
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

    /** review r8 ADV-WOW-7: straight after the result the fight's last 4 s replay at 2× (the KO is the thumbnail the crowd
     *  remembers), with the same pops, sparks and crown roll, then [then] (the ready title rises in). Not the 30-s idle loop. */
    private var replay: Timer? = null
    val replaying get() = replay != null
    fun replayEnd(fight: FightResult?, label: String, pops: Boolean = true, then: () -> Unit) {
        stopReplay()
        if (fight == null || fight.ticks.size < 5) { then(); return }
        ticks = fight.ticks; i = maxOf(0, ticks.size - 80) - 1; banner = ""; bannerLine = ""; pop = null; sparks.clear(); hold = 0; held = 0
        glideMs = 50.0; replayLabel = label
        replay = Timer(50) {
            if (hold > 0) { hold--; return@Timer }
            // the habit tape (pops = false) keeps its long label clear: "HIT 10" sat on top of it (run4_tape/01), sparks stay
            if (i < ticks.size - 1) { i++; tickAt = System.currentTimeMillis(); react(ticks[i]); if (!pops) pop = null
                // r10 P0-3: on the habit tape a tick where the champion does its habit holds 150 ms (first 6), so the eye lands on
                // the move the caption names, not on the ordinary swings between (5 of 8 stills showed the opposite)
                if (!pops && "habit" in ticks[i].events && held < HABIT_HOLDS) { hold = 3; held++ }
                repaint(); return@Timer }
            replay?.stop()
            val done = { if (replay != null) { replay = null; glideMs = 100.0; i = -1; then() } }   // i = -1: the old fight must not lend its hp and clock to the ready header (shots22/15: 72/57, 0.0 OF 20 S)
            if (fight.reason == "ko") { flash = 1.0; shake = 18.0; koAt = System.currentTimeMillis(); Sfx.play(Sfx.Kind.KO)
                Timer(KO_MS.toInt()) { koAt = 0L; done() }.apply { isRepeats = false; start() } }
            else if (fight.challengerWon) { passAt = System.currentTimeMillis(); Timer(KO_MS.toInt()) { passAt = 0L; done() }.apply { isRepeats = false; start() } }
            else done()
        }.also { it.start() }
        repaint()
    }
    private var held = 0
    private val HABIT_HOLDS = 6
    fun stopReplay() { if (replay != null) i = -1; replay?.stop(); replay = null; glideMs = 100.0; koAt = 0L; passAt = 0L }
    /** how long a position glides from one tick to the next: one tick (100 ms live, 50 ms in the 2× replay) */
    private var glideMs = 100.0
    /** who fought in the replay: the header already names the new champion (09.12 shots20/09: the crowned gold one was still KAI) */
    private var replayLabel = ""

    /** The header between fights (fan loop, review r2): the current champion by name, and who is next. */
    fun setHeader(champ: String, champSubline: String, chall: String, challSubline: String, champHp: Int = 150) {
        champLabel = champ; champSub = champSubline; challLabel = chall; challSub = challSubline; restHpA = champHp
        i = -1; winnerSide = 0; trailA = champHp.toDouble(); repaint()   // between fights: full bars, no winner mark (review r3: the new name sat over the old fight's bars)
    }
    /** The winner's initials replace "VISITOR n" on the result screen header (08.12: header said VISITOR 2 while the card said LEO). */
    fun renameChallenger(name: String) { challLabel = name; repaint() }
    /** Result screen: 1 champion side won, 2 challenger side won; the bars stay frozen at the final hp. */
    var winnerSide = 0
    /** tick where sudden death began (-1: none); from then on the clock says SUDDEN DEATH, not a 0.2-s pop word (09.12 autoplay) */
    private var sdAt = -1
        set(v) { field = v; repaint() }
    /** The result header from the fight's outcome record: both sub-lines verbatim, the winning side's drawn big. */
    fun setResult(champSubline: String, challSubline: String, side: Int) { champSub = champSubline; challSub = challSubline; winnerSide = side }
    /** The big header word the last frame drew and its cap height in px, for the fit test. */
    var lastWinner: Pair<String, Int>? = null; private set

    /** QR of the visitor's bot, drawn on the result screen (fan loop: take your bot home). Null hides it. */
    var qr: java.awt.image.BufferedImage? = null
        set(v) { field = v; repaint() }
    var qrCaption = ""

    /** The champion card (review r6 §14 "OUR TOP SOLUTION"): for 6 s the result is a card you photograph or scan, then it
     *  shrinks to the top-right corner of the ready screen for 10 s. Every field comes from the fight result. */
    /** [struck]: [line] is code that left the champion (drawn muted with a line through it) */
    class ResultCard(var tag: String, val outcome: String, val line: String, val sentence: String, val tail: String, val struck: Boolean = false)
    var card: ResultCard? = null
        set(v) { field = v; cornerAt = 0L; cornerTimer?.stop(); repaint() }
    /** The visitor's own "YOUR PICK" card beside the champion card (review r7 change 1): their tag, the line they picked,
     *  WON / LOST / STANDOFF and the score, with their QR, so what the TV labels is what the phone opens. */
    class PickCard(val tag: String, val verdict: String, val letter: String, val rival: String, val line: String, val score: String, val struck: Boolean = false,
                   /** READ THE CHAMP: "A · YOU SHIELD WHEN KAI SWINGS" in place of "ACCEPTED A · REJECTED B" when the pair had a habit */
                   val label: String? = null,
                   /** r10b (03 ADV-03-1): on a loss, what the other change did that won ("the read that wins: …") */
                   val lesson: String? = null)
    var pick: PickCard? = null
        set(v) { field = v; repaint() }
    /** r10b 03 ADV-03-4: the title beat, big, in the top arena (it played only in the lower code pane at 2× the code size, while
     *  the eyes were on the result cards). For [Eviction.TOTAL_MS] + [Eviction.HOLD_MS] the champion card shows the headline, the
     *  fan's line with its tag sliding in, and the line it now runs before (or the one it replaced, struck). The QR stays. */
    class TitlePlate(val headline: String, val newLine: String, val newTag: String, val oldLine: String, val oldTag: String, val struck: Boolean,
                     val at: Long = System.currentTimeMillis())
    /** Whose line each fighter's code line is, for the fired label: 0-based line → tag, absent = the starter (KAI). Null: the
     *  label names no one (the habit tape's plain bot). Set with each fight; the replay of that fight keeps them. */
    var firedByA: Map<Int, String>? = null
    var firedByB: Map<Int, String>? = null
    /** the two fired labels the last frame drew (champion, challenger), for the label test */
    var lastFired: Pair<String, String>? = null; private set
    /** where the replay's title ends, and the event word's left and right edge beside it, for the layout test */
    var lastPop: Triple<Int, Int, Int>? = null; private set
    /** r10c 03 ADV-03-6: today's champions in order (KAI first); drawn as pennants behind the fighters, the holder in gold */
    var lineage: List<String> = listOf("KAI")
    var plate: TitlePlate? = null
        set(v) { field = v; plateTimer?.stop()
            if (v != null) plateTimer = Timer(40) { if (System.currentTimeMillis() - v.at > PLATE_MS) { plateTimer?.stop(); if (plate === v) field = null }; repaint() }.apply { start() }
            repaint() }
    private var plateTimer: Timer? = null
    private val PLATE_MS = Eviction.TOTAL_MS + Eviction.HOLD_MS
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
    class CardLayout(val island: java.awt.Rectangle, val card: java.awt.Rectangle, val qr: java.awt.Rectangle?, val texts: List<Pair<String, java.awt.Rectangle>>, val keepLeftOf: Int = 0, val keepRightOf: Int = 0,
                     val pickCard: java.awt.Rectangle? = null, val pickTexts: List<Pair<String, java.awt.Rectangle>> = emptyList(),
                     /** px per QR module (a whole number by construction) and the code's module count */
                     val qrModule: Int = 0, val qrModules: Int = 0,
                     /** cap height in px of each named field as drawn: tag, outcome, line, sentence, score, caption, pick.* */
                     val caps: Map<String, Int> = emptyMap())
    var lastCardLayout: CardLayout? = null; private set

    companion object {
        /** White quiet zone around the code, in modules. */
        const val QZ = 3
        /** The ready screen's right rail, px at 1920 (review r9 ADV-03-7: a fixed rail, the hero centred left of it). */
        const val RAIL_W = 540
        /** The booth's event mark, top centre between fights (review r9 ADV-03-5). */
        /** room for each sparring fighter beside the A and B keys on the ready screen, px at 1920 */
        const val FIGHTER_W = 190
        const val BRAND = "MADE FOR THE CLOUD9 × JETBRAINS HACKATHON"   // r9 hound R05 P2: not a co-brand
        private fun scale(width: Int) = (width / 1920.0).coerceIn(0.5, 2.0)
        /** The result QR's px per module: 6 at 1920 (review r7: 4.7 px/module failed at 1280 in 14/18 frames), a whole number. */
        fun qrModule(width: Int) = maxOf(1, Math.round(6 * scale(width)).toInt())
        /** Arena panel height for the 6-s result, so the visitor's card holds its QR at [qrModule] px per module:
         *  header 160 + card margins 2×16 + card padding 2×16 + the code + bottom pad 24 + 12 spare (so the champion card keeps a 2-line
         *  code band and a 2-line sentence at 40 px), all scaled like px(). */
        fun resultHeight(width: Int, modules: Int = 49): Int {
            val s = scale(width); fun px(v: Int) = (v * s).toInt()
            return px(160) + 2 * px(16) + 2 * px(16) + (modules + 2 * QZ) * qrModule(width) + px(24) + px(12)
        }
    }

    /** Real cap height of the current font, from the glyph outline of "H" (the 2-m check measures this, not the ascent). */
    private fun capPx(g: Graphics2D): Int = Math.round(g.font.createGlyphVector(g.fontRenderContext, "H").visualBounds.height).toInt()

    private var bannerKeys = false
    /** Step 1 of the ready strip says who wrote the pair: an offline booth runs on the arena's own changes (r10b hound S3). */
    var stepOne = "JUNIE WRITES 2 CHANGES"
    /** r10b 03 ADV-03-3: once the pair is ready, step 2 names the two moves ("A DODGE OR B SWING"): the cold test could not
     *  tell what A and B are on the ready screen (only code at ~20 px in the side pane). */
    var stepTwo = "YOU ACCEPT ONE"
    fun setBanner(text: String, subline: String = "", color: Color = Booth.TEXT, line: String = "", keys: Boolean = false) {
        banner = text; sub = subline; bannerColor = color; bannerLine = line; bannerAge = 0; bannerKeys = keys; repaint()
    }
    /** New words under the banner without restarting its animation (the ready screen learns who wrote the pair). */
    fun setSub(subline: String) { if (sub != subline) { sub = subline; repaint() } }
    /** Swap a name inside the current banner without restarting its animation. */
    fun renameInBanner(from: String, to: String) { sub = sub.replace(from, to); banner = banner.replace(from, to); repaint() }

    fun play(fight: FightResult, champ: String, champSubline: String, chall: String, challSubline: String,
             ticksPerSecond: Int = 10, onTick: (Tick) -> Unit = {}, onDone: () -> Unit) {
        timer?.stop(); stopReplay()
        ticks = fight.ticks; i = 0; banner = ""; sub = ""; bannerLine = ""; pop = null; sparks.clear(); trailA = 150.0; trailB = 150.0
        winnerSide = 0; sdAt = ticks.indexOfFirst { "suddendeath" in it.events }
        champLabel = champ; champSub = champSubline; challLabel = chall; challSub = challSubline
        ticks.firstOrNull()?.let(onTick)
        timer = Timer(1000 / ticksPerSecond) {
            if (hold > 0) { hold--; return@Timer }
            if (i < ticks.size - 1) {
                i++; tickAt = System.currentTimeMillis()
                val t = ticks[i]
                react(t)
                onTick(t); repaint()
            } else {
                timer?.stop()
                if (fight.reason == "ko") {
                    flash = 1.0; shake = 18.0; koAt = System.currentTimeMillis(); Sfx.play(Sfx.Kind.KO)
                    Timer(KO_MS.toInt()) { koAt = 0L; onDone() }.apply { isRepeats = false; start() }
                } else if (fight.challengerWon) { passAt = System.currentTimeMillis()
                    Timer(KO_MS.toInt()) { passAt = 0L; onDone() }.apply { isRepeats = false; start() }
                } else onDone()
            }
        }.also { it.start() }
        repaint()
    }

    /** Turns a tick's events into effects: event word, hit-stop, shake, sparks. */
    private fun react(t: Tick) {
        val w = eventWord(t) ?: return
        pop = w; popFrames = 0; popTick = i
        val big = w.first.startsWith("COUNTER") || w.first.startsWith("HIT")
        if (w.first.startsWith("SUDDEN")) hold = 8   // 0.8 s: the rule change has to be read, not flashed
        if (big) { hold = 1; shake = if (w.first.startsWith("COUNTER")) 14.0 else 8.0 }
        // ADV-WOW-8: a thump on a hit, a clang on a block
        if (big) Sfx.play(Sfx.Kind.HIT) else if (w.first.startsWith("BLOCKED")) Sfx.play(Sfx.Kind.CLANG)
        // sparks fly from the one who got hit, in the attacker's colour
        // BLOCKED is coloured by the blocker, who took the (cut) blow: the sparks fly from them
        val hitRight = if (w.first.startsWith("BLOCKED")) w.second != Booth.GOLD else w.second == Booth.GOLD
        val x = if (hitRight) lastXb + lastBlock * 0.2 else lastXa + lastBlock * 0.8
        val y = lastFloor - 140 * lastSc
        repeat(if (big) 26 else 12) {
            val ang = Math.random() * Math.PI * 2; val sp = 3 + Math.random() * 9
            sparks += Spark(x, y, Math.cos(ang) * sp, Math.sin(ang) * sp - 3, 22 + (Math.random() * 14).toInt(), w.second)
        }
    }

    /** The caption's line box: 27 px (about 20 px cap, review r6 2-m floor), shrunk only to fit its width. */
    private fun capHeight(g: Graphics2D, px: (Int) -> Int): Int { g.font = Booth.mono(Font.BOLD, px(27).toFloat()); return g.fontMetrics.ascent + px(8) }

    /** Whole px per module that fit [maxSide] with the quiet zone (review r7: never a fractional scale). */
    private fun fitModule(img: java.awt.image.BufferedImage, maxSide: Int) = maxOf(1, maxSide / (img.width + 2 * QZ))
    private fun qrSide(img: java.awt.image.BufferedImage, m: Int) = (img.width + 2 * QZ) * m

    /** The code on a white square: a [QZ]-module quiet zone, each module exactly [m] × [m] px. Returns the side. */
    private fun drawQrModules(g: Graphics2D, img: java.awt.image.BufferedImage, wx: Int, wy: Int, m: Int): Int {
        val side = qrSide(img, m)
        g.color = Color.WHITE; g.fillRect(wx, wy, side, side)
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
        g.drawImage(img, wx + QZ * m, wy + QZ * m, img.width * m, img.height * m, null)
        return side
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
        // as big as the island allows at a whole number of px per module: a phone reads it from a step away
        val side = qrSide(img, fitModule(img, (ah - px(10) - capH - px(14)).coerceAtLeast(px(120))))
        val wx = ax + aw - px(16) - side; val wy = ay + ah - px(14) - side
        if (draw) drawQrModules(g, img, wx, wy, side / (img.width + 2 * QZ))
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

    /** Wraps [text] at spaces into at most [max] lines of [w] px; a word wider than [w] and the rest past [max] are cut with an ellipsis. */
    private fun wrapMax(g: Graphics2D, text: String, w: Int, max: Int): List<String> {
        if (text.isBlank()) return emptyList()
        val all = wrap(g, text, w).map { ellipsize(g, it, w) }
        return if (all.size <= max) all else all.take(max - 1) + ellipsize(g, all.drop(max - 1).joinToString(" "), w)
    }

    /** The 6-s result, split (review r7 change 1): the left half is the title holder's card (tag, outcome, the line in a gold
     *  band, Junie's sentence, the score), the right half the visitor's own "YOUR PICK" card with THEIR QR, so the TV labels
     *  the card the phone opens. Text at 40 px (≈ 28 px cap at 1920: the 2-m floor, review r7 change 2); the QR at a whole
     *  number of px per module, 6 at 1920. Short of room, Junie's sentence goes to one line first, then one scale factor k
     *  shrinks the text (bounded: k ≥ 0.5); the QR loses modules only when its own column cannot hold it. */
    private fun paintCard(g: Graphics2D, c: ResultCard, ax: Int, ay: Int, aw: Int, ah: Int, alpha: Double, px: (Int) -> Int) {
        val texts = ArrayList<Pair<String, java.awt.Rectangle>>(); val pickTexts = ArrayList<Pair<String, java.awt.Rectangle>>()
        val caps = HashMap<String, Int>()
        val p = pick; val img = qr
        val right = p != null || img != null
        val split = if (right) ax + aw / 2 else ax + aw
        val cx = ax + px(16); val cy = ay + px(16); val cw = (if (right) split - px(8) else ax + aw - px(16)) - cx; val chh = ah - px(32)
        val padX = px(28); val padY = px(18)
        val iw = cw - 2 * padX; val ih = chh - 2 * padY
        g.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha.toFloat().coerceIn(0f, 1f))
        g.color = Booth.ISLAND; g.fillRoundRect(cx, cy, cw, chh, px(16), px(16))
        g.color = Booth.GOLD; g.stroke = BasicStroke(maxOf(2f, px(2).toFloat())); g.drawRoundRect(cx, cy, cw, chh, px(16), px(16))

        fun box(list: MutableList<Pair<String, java.awt.Rectangle>>, text: String, x: Int, base: Int) { val fm = g.fontMetrics; list += text to java.awt.Rectangle(x, base - capHeightOf(g), fm.stringWidth(text), capHeightOf(g) + fm.descent) }
        val pl = plate?.takeIf { System.currentTimeMillis() - it.at <= PLATE_MS }
        if (pl != null) {
            val t = (System.currentTimeMillis() - pl.at).toDouble()
            val x0 = cx + padX
            g.font = Booth.mono(Font.BOLD, px(56).toFloat()); shrinkTo(g, pl.headline, iw, px(28).toFloat())
            val headF = g.font; val headCap = capHeightOf(g)
            g.font = Booth.mono(Font.BOLD, px(34).toFloat()); val codeF = g.font; val cap = capHeightOf(g); val bandPad = px(14)
            val bandH = cap + 2 * bandPad; val gap = px(16)
            val total = headCap + gap + px(8) + 2 * bandH + gap
            var y = cy + padY + ((ih - total) / 2).coerceAtLeast(0)
            g.font = headF; g.color = Booth.GOLD; y += headCap; caps["plate.head"] = capPx(g)
            g.drawString(pl.headline, x0, y); box(texts, pl.headline, x0, y)
            y += gap + px(8)
            fun band(code: String, tag: String, top: Int, now: Boolean, slide: Double) {
                g.font = codeF
                val pillW = g.fontMetrics.stringWidth(tag) + px(28)
                g.color = if (now) Color(0x3A3220) else Booth.ISLAND2; g.fillRoundRect(x0, top, iw, bandH, px(10), px(10))
                g.color = if (now) Booth.GOLD else Booth.DIM; g.fillRect(x0, top, px(6), bandH)
                val base = top + bandPad + cap
                val room = iw - pillW - px(24) - bandPad
                val shown = ellipsize(g, code, room)
                g.color = if (now) Booth.TEXT else Booth.MUTED
                // the fan's line slides in from the right edge over the first 300 ms (ease-out), the line below it steps down
                val dx = (slide * iw).toInt()
                g.drawString(shown, x0 + bandPad + px(6) + dx, base); if (slide == 0.0) box(texts, shown, x0 + bandPad + px(6), base)
                if (!now && pl.struck) strike(g, shown, x0 + bandPad + px(6), base)
                val px0 = x0 + iw - pillW - px(8) + dx
                g.color = if (now) Booth.CORAL else Booth.ISLAND; g.fillRoundRect(px0, top + px(8), pillW, bandH - px(16), px(12), px(12))
                g.color = if (now) Booth.STAGE else Booth.MUTED; g.drawString(tag, px0 + px(14), base)
            }
            val e = (t / 300.0).coerceIn(0.0, 1.0); val slide = (1 - e) * (1 - e) * (1 - e)
            // the old line steps down one row as the new one comes in (drawn first, so the new one passes over it)
            band(pl.oldLine, pl.oldTag, y + ((bandH + px(10)) * e).toInt(), false, 0.0)
            band(pl.newLine, "← ${pl.newTag}", y, true, slide)
            caps["plate"] = 1
        } else {
        // rows: [tag + outcome] [code band ≤ 2 lines] [sentence ≤ 2 lines] [score]; measure, then fall back as the doc says
        class Rows(val tagF: Font, val outF: Font, val outBelow: Boolean, val codeF: Font, val code: List<String>, val codeLead: Int, val sentF: Font, val sent: List<String>,
                   val tailF: Font, val tail: String, val gap: Int, val bandPad: Int, val headGap: Int, val h: Int)
        fun measure(k: Double, maxSent: Int): Rows {
            fun f(v: Int) = Booth.mono(Font.BOLD, (px(v) * k).toFloat())
            g.font = f(96); shrinkTo(g, c.tag, iw, (px(40) * k).toFloat()); val tagF = g.font; val tagCap = capHeightOf(g); val tagW = g.fontMetrics.stringWidth(c.tag)
            g.font = f(40); val outF = g.font; val outW = g.fontMetrics.stringWidth(c.outcome); val outCap = capHeightOf(g)
            val gap = (px(12) * k).toInt()
            val outBelow = tagW + px(24) + outW > iw
            g.font = f(40); val bandPad = (px(12) * k).toInt(); val codeF = g.font
            val code = wrapMax(g, c.line, iw - 2 * bandPad - px(6), 2); val codeCap = capHeightOf(g); val codeLead = g.fontMetrics.height
            g.font = f(40); val sentF = g.font
            val sent = wrapMax(g, c.sentence, iw, maxSent); val sentLine = g.fontMetrics.height; val sentCap = capHeightOf(g)
            g.font = f(40); val tailF = g.font; val tail = ellipsize(g, c.tail, iw); val tailCap = capHeightOf(g)
            // under the tag row: room for its descent, so the band never touches the 96-px tag
            val headGap = maxOf(gap + px(4), g.getFontMetrics(if (outBelow) outF else tagF).descent)
            var h = tagCap + (if (outBelow) gap + outCap else 0) + headGap
            if (code.isNotEmpty()) h += codeCap + (code.size - 1) * codeLead + 2 * bandPad + gap + px(4)
            if (sent.isNotEmpty()) h += sentCap + (sent.size - 1) * sentLine + gap + px(4)
            h += tailCap + px(6)   // descenders of the last row
            return Rows(tagF, outF, outBelow, codeF, code, codeLead, sentF, sent, tailF, tail, gap, bandPad, headGap, h)
        }
        // review r8 ADV-02-7: the sentence is the half a non-coder reads, so it keeps 2 lines down to 0.75 of the size before it is
        // cut to one line with "…" ("Dodge when in striking distance an…" on 09.12 frames)
        var rows = measure(1.0, 2)
        var k = 1.0
        while (rows.h > ih && k > 0.75) { k -= 0.05; rows = measure(k, 2) }
        if (rows.h > ih) { k = 1.0; rows = measure(1.0, 1); while (rows.h > ih && k > 0.5) { k -= 0.05; rows = measure(k, 1) } }

        caps["lines.code"] = rows.code.size; caps["lines.sentence"] = rows.sent.size; caps["k%"] = (k * 100).toInt()
        val x0 = cx + padX
        var y = cy + padY + ((ih - rows.h) / 2).coerceAtLeast(0)
        g.font = rows.tagF; g.color = Booth.GOLD; y += capHeightOf(g); caps["tag"] = capPx(g)
        g.drawString(c.tag, x0, y); box(texts, c.tag, x0, y)
        val tagW = g.fontMetrics.stringWidth(c.tag)
        g.font = rows.outF; g.color = Booth.TEXT; caps["outcome"] = capPx(g)
        if (rows.outBelow) { y += rows.gap + capHeightOf(g); val o = ellipsize(g, c.outcome, iw); g.drawString(o, x0, y); box(texts, o, x0, y) }
        else { g.drawString(c.outcome, x0 + tagW + px(24), y); box(texts, c.outcome, x0 + tagW + px(24), y) }
        y += rows.headGap
        if (rows.code.isNotEmpty()) {   // the line itself, in a gold band
            g.font = rows.codeF; caps["line"] = capPx(g)
            val bandH = capHeightOf(g) + (rows.code.size - 1) * rows.codeLead + 2 * rows.bandPad
            g.color = Color(0x3A3220); g.fillRoundRect(x0, y, iw, bandH, px(10), px(10))
            g.color = Booth.GOLD; g.fillRect(x0, y, px(6), bandH)
            g.color = if (c.struck) Booth.MUTED else Booth.TEXT
            rows.code.forEachIndexed { n, l -> val b = y + rows.bandPad + capHeightOf(g) + n * rows.codeLead; g.drawString(l, x0 + rows.bandPad + px(6), b); box(texts, l, x0 + rows.bandPad + px(6), b)
                if (c.struck) strike(g, l, x0 + rows.bandPad + px(6), b) }
            y += bandH + rows.gap + px(4)
        }
        if (rows.sent.isNotEmpty()) {
            g.font = rows.sentF; g.color = Booth.TEXT; y += capHeightOf(g); caps["sentence"] = capPx(g)
            rows.sent.forEachIndexed { n, l -> val b = y + n * g.fontMetrics.height; g.drawString(l, x0, b); box(texts, l, x0, b) }
            y += (rows.sent.size - 1) * g.fontMetrics.height + rows.gap + px(4)
        }
        g.font = rows.tailF; g.color = Booth.MUTED; y += capHeightOf(g); caps["score"] = capPx(g)
        g.drawString(rows.tail, x0, y); box(texts, rows.tail, x0, y)

        }

        // right half: the visitor's own card and their QR
        var qrBox: java.awt.Rectangle? = null; var m = 0; var pickBox: java.awt.Rectangle? = null
        if (right) {
            val rx = split + px(8); val ry = cy; val rw = ax + aw - px(16) - rx; val rh = chh; val pp = px(16)
            g.color = Booth.ISLAND; g.fillRoundRect(rx, ry, rw, rh, px(16), px(16))
            g.color = Booth.CORAL; g.stroke = BasicStroke(maxOf(2f, px(2).toFloat())); g.drawRoundRect(rx, ry, rw, rh, px(16), px(16))
            pickBox = java.awt.Rectangle(rx, ry, rw, rh)
            var qx = rx + rw - pp
            if (img != null) {
                m = qrModule(width)
                while (m > 1 && (qrSide(img, m) > rh - 2 * pp || qrSide(img, m) > rw - 2 * pp - px(280))) m--
                val side = qrSide(img, m); qx = rx + rw - pp - side; val qy = ry + (rh - side) / 2
                drawQrModules(g, img, qx, qy, m); qrBox = java.awt.Rectangle(qx, qy, side, side)
            }
            val tx = rx + pp + px(10); val tw = qx - px(22) - tx
            val top = ry + pp + px(6); val bottom = ry + rh - pp - px(4)
            // the caption at the foot of the text column, beside the QR it names
            g.font = Booth.mono(Font.BOLD, px(40).toFloat()); shrinkTo(g, qrCaption, tw, px(24).toFloat())
            val capText = ellipsize(g, qrCaption, tw); val capBase = bottom - g.fontMetrics.descent; caps["caption"] = capPx(g)
            g.color = Booth.TEXT; g.drawString(capText, tx, capBase); box(pickTexts, capText, tx, capBase)
            val capTop = capBase - capHeightOf(g)
            if (p != null) {
                class PRows(val labF: Font, val lab: String, val tagF: Font, val verF: Font, val verBelow: Boolean, val codeF: Font, val code: List<String>, val lead: Int, val scoreF: Font, val score: String, val gap: Int, val bandPad: Int, val h: Int,
                            val lesF: Font? = null, val les: List<String> = emptyList())
                fun measureP(k: Double, maxCode: Int, lesson: Boolean = true): PRows {
                    fun f(v: Int) = Booth.mono(Font.BOLD, (px(v) * k).toFloat())
                    val gap = (px(14) * k).toInt()
                    // review r8: the game's name as the action on screen; rival + score sit on the champion card
                    g.font = f(28); val lab = ellipsize(g, p.label ?: "ACCEPTED ${p.letter} · REJECTED ${if (p.letter == "A") "B" else "A"}", tw); val labF = g.font; var h = capHeightOf(g) + g.fontMetrics.descent
                    g.font = f(64); shrinkTo(g, p.tag, tw, (px(32) * k).toFloat()); val tagF = g.font; val tagW = g.fontMetrics.stringWidth(p.tag); h += gap + capHeightOf(g)
                    g.font = f(40); val verF = g.font; val verBelow = tagW + px(20) + g.fontMetrics.stringWidth(p.verdict) > tw
                    if (verBelow) h += gap + capHeightOf(g)
                    h += maxOf(g.fontMetrics.descent, g.getFontMetrics(tagF).descent)
                    g.font = Booth.mono(Font.PLAIN, (px(26) * k).toFloat()); val bandPad = (px(10) * k).toInt(); val codeF = g.font
                    val code = wrapMax(g, p.line, tw - 2 * bandPad - px(6), maxCode); val lead = g.fontMetrics.height
                    if (code.isNotEmpty()) h += gap + capHeightOf(g) + (code.size - 1) * lead + 2 * bandPad
                    g.font = f(40); val scoreF = g.font; val score = ellipsize(g, p.score, tw); h += gap + capHeightOf(g) + g.fontMetrics.descent
                    var lesF: Font? = null; var les = emptyList<String>()
                    if (lesson && !p.lesson.isNullOrBlank()) { g.font = f(28); lesF = g.font; les = wrapMax(g, p.lesson.uppercase(), tw, 2); h += gap + capHeightOf(g) + (les.size - 1) * g.fontMetrics.height }
                    return PRows(labF, lab, tagF, verF, verBelow, codeF, code, lead, scoreF, score, gap, bandPad, h, lesF, les)
                }
                val room = capTop - px(12) - top
                var pr = measureP(1.0, 2); var pk = 1.0
                if (pr.h > room) pr = measureP(1.0, 1)
                while (pr.h > room && pk > 0.5) { pk -= 0.05; pr = measureP(pk, 1) }
                // a short arena: the lesson row goes before the rest is squeezed further (r10b ADV-03-1; the score stays)
                if (pr.h > room) { pk = 1.0; pr = measureP(1.0, 1, lesson = false); while (pr.h > room && pk > 0.5) { pk -= 0.05; pr = measureP(pk, 1, lesson = false) } }
                var py = top
                g.font = pr.labF; g.color = Booth.MUTED; py += capHeightOf(g); g.drawString(pr.lab, tx, py); box(pickTexts, pr.lab, tx, py)
                py += g.fontMetrics.descent
                g.font = pr.tagF; g.color = if (p.verdict == "WON") Booth.GOLD else Booth.CORAL; py += pr.gap + capHeightOf(g); caps["pick.tag"] = capPx(g)
                g.drawString(p.tag, tx, py); box(pickTexts, p.tag, tx, py); val tagW = g.fontMetrics.stringWidth(p.tag); val tagDesc = g.fontMetrics.descent
                g.font = pr.verF; g.color = Booth.TEXT; caps["pick.verdict"] = capPx(g)
                if (pr.verBelow) { py += pr.gap + capHeightOf(g); val v = ellipsize(g, p.verdict, tw); g.drawString(v, tx, py); box(pickTexts, v, tx, py) }
                else { g.drawString(p.verdict, tx + tagW + px(20), py); box(pickTexts, p.verdict, tx + tagW + px(20), py) }
                py += maxOf(g.fontMetrics.descent, tagDesc)
                if (pr.code.isNotEmpty()) {
                    g.font = pr.codeF; py += pr.gap; caps["pick.line"] = capPx(g)
                    val bandH = capHeightOf(g) + (pr.code.size - 1) * pr.lead + 2 * pr.bandPad
                    g.color = Color(0x3E2226); g.fillRoundRect(tx, py, tw, bandH, px(8), px(8))
                    g.color = Booth.CORAL; g.fillRect(tx, py, px(5), bandH)
                    g.color = if (p.struck) Booth.MUTED else Booth.TEXT
                    pr.code.forEachIndexed { n, l -> val b = py + pr.bandPad + capHeightOf(g) + n * pr.lead; g.drawString(l, tx + pr.bandPad + px(6), b); box(pickTexts, l, tx + pr.bandPad + px(6), b)
                        if (p.struck) strike(g, l, tx + pr.bandPad + px(6), b) }
                    py += bandH
                }
                g.font = pr.scoreF; g.color = Booth.MUTED; py += pr.gap + capHeightOf(g); caps["pick.score"] = capPx(g)
                g.drawString(pr.score, tx, py); box(pickTexts, pr.score, tx, py)
                if (pr.lesF != null && pr.les.isNotEmpty()) {
                    py += g.fontMetrics.descent; g.font = pr.lesF; g.color = Booth.GOLD; py += pr.gap; caps["pick.lesson"] = capPx(g)
                    pr.les.forEachIndexed { n, l -> val b = py + capHeightOf(g) + n * g.fontMetrics.height; g.drawString(l, tx, b); box(pickTexts, l, tx, b) }
                }
            }
        }
        g.composite = AlphaComposite.SrcOver
        lastCardLayout = CardLayout(java.awt.Rectangle(ax, ay, aw, ah), java.awt.Rectangle(cx, cy, cw, chh), qrBox, texts + pickTexts,
            pickCard = pickBox, pickTexts = pickTexts, qrModule = m, qrModules = img?.width ?: 0, caps = caps)
    }

    /** A line through [text] drawn at ([x], baseline [base]) in the current font and colour, at half the cap height. */
    private fun strike(g: Graphics2D, text: String, x: Int, base: Int) {
        val y = base - capHeightOf(g) / 2; val old = g.stroke
        g.stroke = BasicStroke(maxOf(2f, capHeightOf(g) / 9f)); g.drawLine(x, y, x + g.fontMetrics.stringWidth(text), y); g.stroke = old
    }

    /** Left edge of the corner card, measured the same way [paintCorner] lays it out. */
    private fun cornerLeft(g: Graphics2D, ax: Int, aw: Int, ah: Int, titleRight: Int, px: (Int) -> Int): Int {
        val right = ax + aw - px(16); val capH = capHeight(g, px)
        val side = cornerSide(ah - px(32), capH, px)
        val qrLeft = right - px(12) - side
        val textW = minOf(px(340), qrLeft - px(20) - maxOf(titleRight + px(28), ax + aw / 2) - px(20))
        return if (textW >= px(150)) qrLeft - px(20) - textW - px(20) else qrLeft - px(12)
    }

    /** The corner QR's side: as big as the corner allows at a whole number of px per module. */
    private fun cornerSide(innerH: Int, capH: Int, px: (Int) -> Int): Int {
        val img = qr ?: return 0
        return qrSide(img, fitModule(img, (innerH - px(12) - capH - px(12)).coerceAtLeast(px(80))))
    }

    /** What the last ready screen drew, for the layout test: the title with its keys, the sub-line, the step strip, the right rail. */
    class ReadyLayout(val title: java.awt.Rectangle, val sub: java.awt.Rectangle, val strip: java.awt.Rectangle, val rail: java.awt.Rectangle, val subText: String)
    var lastReady: ReadyLayout? = null; private set
    /** The brand mark's box on the last frame between fights (null during a fight, when the clock sits there). */
    var lastBrand: java.awt.Rectangle? = null; private set

    /** The ready screen, one layout for every state (review r9 ADV-03-7: 00 / 05 / 10 were three different screens). The title,
     *  its A / B keys, the sub-line and the three steps are centred in the space left of a fixed right rail; the rail holds the
     *  last fan's card (10 s), then their plain QR, and before the first fight a note that a card comes after the fight. */
    private fun paintReady(g: Graphics2D, c: ResultCard?, ax: Int, ay: Int, aw: Int, ah: Int, ease: Double, px: (Int) -> Int) {
        val railRight = ax + aw - px(16); val railLeft = railRight - px(RAIL_W)
        // the rail runs almost the island's full height, so the plain QR keeps the px per module it had at the island's edge
        val top = ay + px(8); val bottom = ay + ah - px(8)
        val left = ax + px(32); val right = railLeft - px(24); val cx = (left + right) / 2; val room = right - left
        g.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, ease.toFloat().coerceIn(0f, 1f))
        // the title and its keys: as big as fits the left space (key 110 + ring + 48 gap on each side)
        var size = (px(96) * (1.25 - 0.25 * ease)).toFloat()
        g.font = Booth.mono(Font.BOLD, size)
        // review r10 (plan 7, "no fighters on the ready screen"): the champion and the next challenger spar either side of the keys,
        // far enough out that a swing or a shield never reaches a key (fix_run10 19: the swing crossed the B key)
        val fW = px(FIGHTER_W)
        while (size > px(40) && g.fontMetrics.stringWidth(banner) + 2 * (px(110) + px(54) + fW) > room) { size -= 2f; g.font = Booth.mono(Font.BOLD, size) }
        val base = ay + ah / 2
        val bw = g.fontMetrics.stringWidth(banner)
        g.color = bannerColor; g.drawString(banner, cx - bw / 2, base)
        val keysW = bw + 2 * (px(110) + px(54))
        val titleBox = java.awt.Rectangle(cx - keysW / 2 - fW, base - g.fontMetrics.ascent, keysW + 2 * fW, g.fontMetrics.ascent + g.fontMetrics.descent)
        drawKeys(g, banner, base, px, cx)
        val (pc, pb) = SPAR[sparPhase()]
        val fsc = px(150) / Brawler.HEIGHT
        Brawler.draw(g, pc, champ = true, tag = "", x = (cx - keysW / 2 - fW + px(42)).toDouble(), floor = (base + px(10)).toDouble(), sc = fsc, mirror = false)
        Brawler.draw(g, pb, champ = false, tag = "?", x = (cx + keysW / 2 + fW - px(42)).toDouble(), floor = (base + px(10)).toDouble(), sc = fsc, mirror = true)
        sparShown = true
        subFont(g, sub, room - px(16), px(38), px(22)); g.color = Booth.MUTED
        val sw = g.fontMetrics.stringWidth(sub); val sy = base + px(64)
        g.drawString(sub, cx - sw / 2, sy)
        val subBox = java.awt.Rectangle(cx - sw / 2, sy - g.fontMetrics.ascent, sw, g.fontMetrics.ascent + g.fontMetrics.descent)
        // review r8 ADV-02-2/03-5 + team brief: how a round goes, in three steps, before anyone presses
        val steps = listOf("1" to stepOne, "2" to stepTwo, "3" to "THE BOTS FIGHT · HANDS OFF")
        var ss = 28
        fun stripW(): Int { g.font = Booth.mono(Font.BOLD, px(ss).toFloat()); val fm = g.fontMetrics
            return steps.sumOf { fm.stringWidth(it.first) + px(14) + fm.stringWidth(it.second) } + 2 * fm.stringWidth("   →   ") }
        while (ss > 14 && stripW() > room - px(16)) ss -= 2
        val stw = stripW(); var x = cx - stw / 2; val y = ay + ah - px(34)
        g.font = Booth.mono(Font.BOLD, px(ss).toFloat()); val fm = g.fontMetrics
        val stripBox = java.awt.Rectangle(x, y - fm.ascent, stw, fm.ascent + fm.descent)
        steps.forEachIndexed { n, (k, t) ->
            g.color = Booth.GOLD; g.drawString(k, x, y); x += fm.stringWidth(k) + px(14)
            g.color = Booth.TEXT; g.drawString(t, x, y); x += fm.stringWidth(t)
            if (n < steps.size - 1) { g.color = Booth.DIM; g.drawString("   →   ", x, y); x += fm.stringWidth("   →   ") }
        }
        g.composite = AlphaComposite.SrcOver
        val rail = java.awt.Rectangle(railLeft, top, railRight - railLeft, bottom - top)
        if (c != null && cornerAt != 0L) paintCorner(g, c, ax, ay, aw, ah, titleBox.x + titleBox.width, px, railLeft) else paintRail(g, rail, ax, ay, aw, ah, px)
        lastReady = ReadyLayout(titleBox, subBox, stripBox, rail, sub)
    }

    /** The right rail without a corner card: the last fan's QR under "<TAG> · TAKE YOUR CARD", or, before the first fight,
     *  what every player gets (review r9 R02: "nothing promises a card" on the first screen). */
    private fun paintRail(g: Graphics2D, r: java.awt.Rectangle, ax: Int, ay: Int, aw: Int, ah: Int, px: (Int) -> Int) {
        g.color = Booth.ISLAND2; g.fillRoundRect(r.x, r.y, r.width, r.height, px(16), px(16))
        g.color = Booth.DIM; g.stroke = BasicStroke(maxOf(1f, px(2).toFloat())); g.drawRoundRect(r.x, r.y, r.width, r.height, px(16), px(16))
        val texts = ArrayList<Pair<String, java.awt.Rectangle>>()
        val img = qr
        var qrBox: java.awt.Rectangle? = null; var m = 0
        if (img != null) {
            val capH = capHeight(g, px)
            // the caption sits px(8) above the QR, so that gap is reserved too (r10 K6: a shorter link gave a smaller QR version,
            // the QR filled the rail and the caption rose 1 px out of it)
            val top = px(6) + capH + px(8)
            m = fitModule(img, minOf(r.height - top - px(6), r.width - 2 * px(16)).coerceAtLeast(px(80)))
            val side = qrSide(img, m)
            val qy = r.y + top + ((r.height - top - px(6) - side) / 2).coerceAtLeast(0)
            val qx = r.x + (r.width - side) / 2
            drawQrModules(g, img, qx, qy, m); qrBox = java.awt.Rectangle(qx, qy, side, side)
            texts += qrCaption to drawCaption(g, qrCaption, r.x + r.width / 2, qy - px(8) - g.fontMetrics.descent, r.x + px(12), r.x + r.width - px(12), px)
        } else {
            val head = "YOUR CARD"; val body = "After your fight, your card and its QR show up here."
            g.font = Booth.mono(Font.BOLD, px(40).toFloat()); shrinkTo(g, head, r.width - 2 * px(24), px(20).toFloat())
            val hh = capHeightOf(g)
            val hf = g.font
            g.font = Booth.mono(Font.BOLD, px(26).toFloat())
            var lines = wrapMax(g, body, r.width - 2 * px(24), 4)
            while (g.font.size > px(14) && hh + px(20) + lines.size * g.fontMetrics.height > r.height - 2 * px(20)) { g.font = g.font.deriveFont(g.font.size2D - 1f); lines = wrapMax(g, body, r.width - 2 * px(24), 4) }
            val bf = g.font; val lh = g.fontMetrics.height
            var y = r.y + (r.height - (hh + px(20) + lines.size * lh)) / 2 + hh
            g.font = hf; g.color = Booth.MUTED; val hw = g.fontMetrics.stringWidth(head)
            g.drawString(head, r.x + (r.width - hw) / 2, y); texts += head to java.awt.Rectangle(r.x + (r.width - hw) / 2, y - hh, hw, hh + g.fontMetrics.descent)
            g.font = bf; g.color = Booth.DIM; y += px(20)
            for (l in lines) { y += lh; val w = g.fontMetrics.stringWidth(l); g.drawString(l, r.x + (r.width - w) / 2, y - g.fontMetrics.descent)
                texts += l to java.awt.Rectangle(r.x + (r.width - w) / 2, y - lh, w, lh) }
        }
        lastCardLayout = CardLayout(java.awt.Rectangle(ax, ay, aw, ah), r, qrBox, texts, qrModule = m, qrModules = img?.width ?: 0)
    }

    /** Ready screen, 10 s: the card shrinks into the top-right corner, clear of the title. It shows the visitor's own card
     *  (tag, their verdict and pick, the score) beside their QR, so "TAKE YOUR CARD" names the card the phone opens (review r7). */
    private fun paintCorner(g: Graphics2D, c: ResultCard, ax: Int, ay: Int, aw: Int, ah: Int, titleRight: Int, px: (Int) -> Int, railLeft: Int? = null) {
        val img = qr
        val texts = ArrayList<Pair<String, java.awt.Rectangle>>()
        val inset = if (railLeft != null) px(8) else px(16)   // in the ready rail: the rail's own top and bottom
        val right = ax + aw - px(16); val top = ay + inset; val bottom = ay + ah - inset
        val capH = capHeight(g, px)
        // in the ready rail the QR leaves the tag column at least 170 px (at 1920), at a whole number of px per module
        val side = cornerSide(bottom - top, capH, px).let { s0 -> if (railLeft == null || img == null) s0 else
            minOf(s0, qrSide(img, fitModule(img, (right - px(12) - (railLeft + px(40) + px(170))).coerceAtLeast(px(80))))) }
        val qrLeft = right - px(12) - side
        val minLeft = railLeft ?: maxOf(titleRight + px(28), ax + aw / 2)
        val textW = if (railLeft != null) qrLeft - px(20) - railLeft - px(20) else minOf(px(340), qrLeft - px(20) - minLeft - px(20))
        val left = if (railLeft != null) railLeft else if (textW >= px(150)) qrLeft - px(20) - textW - px(20) else qrLeft - px(12)
        // shrink in: the rectangle travels from the whole island to the corner in 0.3 s, then the contents fade in
        val k = min(1.0, bannerAge / 18.0); val e = 1 - (1 - k) * (1 - k) * (1 - k)
        fun lerp(a: Int, b: Int) = (a + (b - a) * e).toInt()
        val rx = lerp(ax + px(16), left); val ry = top; val rw = lerp(aw - px(32), right - left); val rh = bottom - top
        // while it travels only the gold rule moves (08.12 run: a filled box covered BEAT <NAME> for the first frames of the ready screen)
        if (e >= 1.0) { g.color = Booth.ISLAND2; g.fillRoundRect(rx, ry, rw, rh, px(16), px(16)) }
        val p = pick
        g.color = if (p == null || p.verdict == "WON") Booth.GOLD else Booth.CORAL; g.stroke = BasicStroke(maxOf(2f, px(2).toFloat())); g.drawRoundRect(rx, ry, rw, rh, px(16), px(16))
        val a = ((bannerAge - 12) / 12.0).coerceIn(0.0, 1.0)
        g.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a.toFloat())
        var qrBox: java.awt.Rectangle? = null
        if (img != null) {
            val wy = bottom - px(12) - side
            drawQrModules(g, img, qrLeft, wy, side / (img.width + 2 * QZ)); qrBox = java.awt.Rectangle(qrLeft, wy, side, side)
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
            row(p?.tag ?: c.tag, 64, 28, if (p == null || p.verdict == "WON") Booth.GOLD else Booth.CORAL, 0)
            row(if (p != null) "${p.verdict} · PICK ${p.letter}" else c.outcome, 28, 16, Booth.TEXT, px(16))
            // the score wraps at its " · " joints rather than losing its seconds to an ellipsis
            g.font = Booth.mono(Font.BOLD, px(22).toFloat())
            val parts = (if (p != null) "${p.rival} · ${p.score}" else c.tail).split(" · "); var cur = ""; var first = true
            for (part in parts) {
                val tryLine = if (cur.isEmpty()) part else "$cur · $part"
                if (cur.isNotEmpty() && g.fontMetrics.stringWidth(tryLine) > textW) { row(cur, 22, 16, Booth.MUTED, if (first) px(14) else px(10)); first = false; cur = part; g.font = Booth.mono(Font.BOLD, px(22).toFloat()) } else cur = tryLine
            }
            if (cur.isNotEmpty()) row(cur, 22, 16, Booth.MUTED, if (first) px(14) else px(10))
        }
        g.composite = AlphaComposite.SrcOver
        lastCardLayout = CardLayout(java.awt.Rectangle(ax, ay, aw, ah), java.awt.Rectangle(left, top, right - left, bottom - top), qrBox, texts, keepRightOf = titleRight,
            qrModule = if (img != null && side > 0) side / (img.width + 2 * QZ) else 0, qrModules = img?.width ?: 0)
    }

    /** The ready screen's sparring loop: one pose pair per [SPAR_MS], champion first (review r10 plan 7). */
    private val SPAR = listOf("idle" to "idle", "attack" to "shield", "idle" to "idle", "shield" to "attack", "forward" to "retreat", "idle" to "idle")
    private val SPAR_MS = 700L
    private var sparShown = false
    private var sparAt = -1
    private fun sparPhase() = System.getenv("AOR_SPAR_PHASE")?.toIntOrNull()?.mod(SPAR.size) ?: ((System.currentTimeMillis() / SPAR_MS) % SPAR.size).toInt()   // env: test shots of one pose

    private fun stepFx() {
        frame++
        // the sparring pair repaints only when its pose changes, and only while the ready screen draws it
        if (sparShown) { val ph = sparPhase(); if (ph != sparAt) { sparAt = ph; repaint() } }
        shake *= 0.82; flash *= 0.88; popFrames++; bannerAge++
        val t = ticks.getOrNull(i)
        if (t != null) { trailA = max(t.ahp.toDouble(), trailA - 1.6); trailB = max(t.bhp.toDouble(), trailB - 1.6) }
        val it = sparks.iterator()
        while (it.hasNext()) { val s = it.next(); s.x += s.vx; s.y += s.vy; s.vy += 0.6; s.vx *= 0.96; s.life--; if (s.life <= 0) it.remove() }
        val gliding = t != null && banner.isEmpty() && (System.currentTimeMillis() - tickAt < 140 || koAt > 0 || passAt > 0)
        if (gliding || shake > 0.3 || flash > 0.02 || sparks.isNotEmpty() || popFrames < 20 || bannerAge < 60 || (t != null && i >= 150)) repaint()
    }

    /** The word for what really happened this tick, with the damage (review r4: BLOCK / WHIFF / PARRY / HIT −10, no generic HIT). */
    private fun eventWord(t: Tick): Pair<String, Color>? {
        fun col(side: Char) = if (side == '0') Booth.GOLD else Booth.CORAL
        fun dmg(side: Char) = t.events.firstOrNull { it.startsWith("$side:hit") }?.removePrefix("$side:hit")?.toIntOrNull()
        if ("suddendeath" in t.events) return "SUDDEN DEATH · NO BLOCKING" to Booth.CORAL   // review r8: 5 s without a blow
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
        sparShown = false   // set again by paintReady while the ready screen is up
        val g = g0.create() as Graphics2D
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.color = Booth.STAGE; g.fillRect(0, 0, width, height)
        val s = (width / 1920.0).coerceIn(0.5, 2.0)        // laid out for a 1920 px wide screen
        fun px(v: Int) = (v * s).toInt()
        fun center(text: String, y: Int) = g.drawString(text, width / 2 - g.fontMetrics.stringWidth(text) / 2, y)
        choice?.let { paintChoice(g, it, ::px); g.dispose(); return }
        val t = ticks.getOrNull(i)
        val ht = if (replay != null) null else t   // the replay must not lend its hp and clock to the header (review r6: DOT over the old fight's 42/120 at 16.0)
        val pad = px(24)

        // header: names, sub-lines, boxed timer, mirrored hp bars with a white damage trail
        val hpA = ht?.ahp ?: restHpA; val hpB = ht?.bhp ?: 150   // between fights a tired champion's bar already shows what it starts on (review r5: TIRED −8 HP over a full bar)
        g.font = Booth.mono(Font.BOLD, px(56).toFloat()); g.color = Booth.GOLD
        g.drawString("♛ $champLabel", pad, px(64))
        val champNameR = pad + g.fontMetrics.stringWidth("♛ $champLabel")
        val maxW = width / 2 - px(140) - pad                                   // never run under the timer box
        // the winning side's sub-line ("WINNER", "WINNER · DEFENDS ×2", "HOLDS · DEFENDED ×2") at 40 px, ≈ 28 px cap at 1920
        // (the 2-m floor; review r7: "WINNER" was 14 px cap), on the name's own baseline beside it, clear of the timer box.
        // It comes verbatim from the fight's outcome record (setResult).
        fun big(text: String, col: Color, from: Int, right: Boolean) {
            g.font = Booth.mono(Font.BOLD, px(40).toFloat()); g.color = col
            val room = if (right) from - px(24) - (width / 2 + px(120)) else (width / 2 - px(120)) - (from + px(24))
            val t = ellipsize(g, text, room)
            g.drawString(t, if (right) from - px(24) - g.fontMetrics.stringWidth(t) else from + px(24), px(64))
            lastWinner = t to capPx(g)
        }
        lastWinner = null
        g.font = Booth.mono(Font.BOLD, px(20).toFloat()); g.color = Booth.MUTED
        if (winnerSide == 1) big(champSub, Booth.GOLD, champNameR, right = false) else g.drawString(champSub, pad, px(96))
        g.font = Booth.mono(Font.BOLD, px(56).toFloat()); g.color = Booth.CORAL
        val challNameL = width - pad - g.fontMetrics.stringWidth(challLabel)
        g.drawString(challLabel, challNameL, px(64))
        g.font = Booth.mono(Font.BOLD, px(20).toFloat()); g.color = Booth.MUTED
        // cut the sentence itself, then add the ellipsis (07.12: cutting the already-ellipsised string looped forever and froze the IDE)
        var body = challSub.trim('"'); var q = challSub
        while (body.length > 4 && g.fontMetrics.stringWidth(q) > maxW) { body = body.dropLast(1).trimEnd(' ', '.', ','); q = "\"$body…\"" }
        if (winnerSide == 2) big(challSub, Booth.CORAL, challNameL, right = true) else g.drawString(q, width - pad - g.fontMetrics.stringWidth(q), px(96))
        val late = t != null && i >= 150 && banner.isEmpty()
        val pulse = if (late) 1.0 + 0.06 * Math.sin(frame / 3.0) else 1.0
        val boxW = px(200); val boxX = width / 2 - boxW / 2
        if (ht != null) {
        g.color = if (late) Color(0x3E2226) else Booth.ISLAND
        g.fill(RoundRectangle2D.Double(boxX.toDouble(), px(8).toDouble(), boxW.toDouble(), px(120).toDouble(), px(20).toDouble(), px(20).toDouble()))
        // counts down during the fight (review r3); on the result it says how long the fight took (r10 P2: "9.5 OF 20 S" read as
        // the length of a 10.5-s fight)
        val over = winnerSide != 0
        val secs = if (ht == null) "20.0" else if (over) String.format("%.1f", minOf(20.0, (i + 1) / 10.0)) else String.format("%.1f", maxOf(0.0, 20.0 - (i + 1) / 10.0))
        g.font = Booth.mono(Font.BOLD, (px(72) * pulse).toFloat()); g.color = if (late) Booth.CORAL else Booth.TEXT
        center(secs, px(86))
        // review r10c 05: "17.0 OF 20 S" read as elapsed time, and "11.6 / SUDDEN DEATH" on a result as 11.6 s of sudden death
        if (sdAt in 0..i && over) { g.font = Booth.mono(Font.BOLD, px(13).toFloat()); g.color = Booth.CORAL; center("S FOUGHT · SUDDEN DEATH", px(116)) }
        else if (sdAt in 0..i) { g.font = Booth.mono(Font.BOLD, px(14).toFloat()); g.color = Booth.CORAL; center("S LEFT · SUDDEN DEATH", px(116)) }
        else { g.font = Booth.mono(Font.PLAIN, px(16).toFloat()); g.color = Booth.DIM; center(if (over) "S FOUGHT" else "S LEFT", px(116)) }
        }
        if (ht == null && winnerSide == 0) {   // review r9 ADV-03-5 / ADV-13-9: whose booth this is, small, where the fight clock sits during a fight; not beside a result's winner line
            // r10 ADV-03-4: the grey line read as filler; no logos (rules: no third-party marks without permission), so white text
            g.font = Booth.mono(Font.BOLD, px(28).toFloat()); g.color = Booth.TEXT
            center(BRAND, px(56)); lastBrand = java.awt.Rectangle(width / 2 - g.fontMetrics.stringWidth(BRAND) / 2, px(56) - g.fontMetrics.ascent, g.fontMetrics.stringWidth(BRAND), g.fontMetrics.height)
        } else lastBrand = null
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
            if (bannerKeys && bannerLine.isEmpty()) {   // the ready screen: one layout before the first fight and between fights
                paintReady(g, c, ax, ay, aw, ah, ease, ::px)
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
            if (bannerKeys && bannerLine.isEmpty()) {   // review r8 ADV-02-2/03-5 + team brief: how a round goes, in three steps, before anyone presses
                val steps = listOf("1" to stepOne, "2" to stepTwo, "3" to "THE BOTS FIGHT · HANDS OFF")
                var size = 28
                fun stripW(): Int { g.font = Booth.mono(Font.BOLD, px(size).toFloat()); val fm = g.fontMetrics
                    return steps.sumOf { fm.stringWidth(it.first) + px(14) + fm.stringWidth(it.second) } + 2 * fm.stringWidth("   →   ") }
                // centred when it fits beside the corner card, else from the island's left edge up to the card (09.12: HANDS OFF ran under it)
                val leftW = (if (rightLeft < ax + aw) rightLeft else ax + aw) - px(24) - (ax + px(40))
                while (size > 18 && stripW() > maxOf(subW, leftW)) size -= 2
                var sx = if (stripW() <= subW) width / 2 - stripW() / 2 else ax + px(40); val sy = ay + ah - px(34)
                g.font = Booth.mono(Font.BOLD, px(size).toFloat()); val fm = g.fontMetrics
                steps.forEachIndexed { n, (k, t) ->
                    g.color = Booth.GOLD; g.drawString(k, sx, sy); sx += fm.stringWidth(k) + px(14)
                    g.color = Booth.TEXT; g.drawString(t, sx, sy); sx += fm.stringWidth(t)
                    if (n < steps.size - 1) { g.color = Booth.DIM; g.drawString("   →   ", sx, sy); sx += fm.stringWidth("   →   ") }
                }
            }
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
        dressRing(g, ax, ay, aw, ah, floorY, ::px)
        // the brawlers (Brawler, direction B): as tall as the island allows, at most the mockup's 0.86 of 1920
        // 72 % of the island's height, so the event word fits above the heads (09.12 frames: HIT −10 sat on both faces)
        val fsc = minOf(0.86 * s, 0.72 * (floorY - ay - px(16)) / Brawler.HEIGHT)
        val block = (190 * fsc).toInt(); val inner = aw - px(80) - block   // close enough to trade blows, bodies never on top of each other
        fun xOf(x: Double) = ax + px(40) + (x / 10.0 * inner).toInt()
        val glide = ((System.currentTimeMillis() - tickAt) / glideMs).coerceIn(0.0, 1.0).let { 1 - (1 - it) * (1 - it) }
        val prevT = ticks.getOrNull(i - 1) ?: t
        val xa = xOf(prevT.ax + (t.ax - prevT.ax) * glide); val xb = xOf(prevT.bx + (t.bx - prevT.bx) * glide).coerceAtLeast(xa + block + px(8))
        lastXa = xa; lastXb = xb; lastFloor = floorY; lastBlock = block; lastSc = fsc
        // while an event word is up, both action labels come from the tick it belongs to (review r5: DODGED over ATTACK/ATTACK,
        // because the word stays one tick longer than its actions)
        val popOn = pop != null && popFrames < 24 && i - popTick in 0..1
        val acts = if (popOn) ticks.getOrNull(popTick) ?: t else t
        fun hurt(side: Char) = acts.events.any { it.startsWith("${if (side == '0') '1' else '0'}:hit") } && acts.events.none { it.startsWith("$side:parry") }
        val poseA = if (acts.ahp <= 0) "ko" else if (hurt('0')) "hit" else Brawler.pose(acts.aact)
        val poseB = if (acts.bhp <= 0) "ko" else if (hurt('1')) "hit" else Brawler.pose(acts.bact)
        val roll = if (koAt > 0) ((System.currentTimeMillis() - koAt).toDouble() / KO_MS).coerceIn(0.0, 1.0) else 0.0
        // r10c 03 ADV-03-5: a title by KO, the crown arcs from the fallen champion to the challenger's head over the KO hold and stays there;
        // a title on points does the same from the standing champion's head (19.12: on points the crown never moved)
        val ko = koAt > 0 && poseA == "ko" && poseB != "ko"
        val onPoints = passAt > 0 && poseA != "ko" && poseB != "ko"
        val pass = ko || onPoints
        val flight = if (onPoints) ((System.currentTimeMillis() - passAt).toDouble() / KO_MS).coerceIn(0.0, 1.0) else roll
        fighter(g, xa, floorY, block, fsc, Booth.GOLD, acts.aact, poseA, left = true, s = s, squash = if (poseA == "hit") 1 - glide else 0.0, roll = roll, crownLeaves = pass)
        fighter(g, xb, floorY, block, fsc, Booth.CORAL, acts.bact, poseB, left = false, s = s, squash = if (poseB == "hit") 1 - glide else 0.0,
            antenna = !(pass && flight > 0.8))   // the crown lands where the antenna stands
        if (pass) {
            val e = 1 - (1 - flight) * (1 - flight) * (1 - flight)   // ease-out
            val x0 = xa + block / 2.0 + (if (onPoints) 0.0 else 150 * fsc); val y0 = floorY - (if (onPoints) (Brawler.HEIGHT - 22) * fsc else 90 * fsc)
            val x1 = xb + block / 2.0; val y1 = floorY - (Brawler.HEIGHT - 22) * fsc
            val cx = x0 + (x1 - x0) * e; val cy = y0 + (y1 - y0) * e - Math.sin(Math.PI * e) * 160 * fsc
            Brawler.crownAt(g, cx, cy, fsc * (1.0 + 0.35 * Math.sin(Math.PI * e)), 26.0 * (1 - e) + 8.0 * e)
        }
        // hp lost with no blow landed = the stall rule bleeding a bot that has not swung: say so under that bot (review r4)
        ticks.getOrNull(i - 1)?.let { prev ->
            g.font = Booth.mono(Font.BOLD, px(26).toFloat()); g.color = Booth.MUTED
            val la = prev.ahp - t.ahp; val lb = prev.bhp - t.bhp
            val sy = maxOf(ay + px(34), floorY - (Brawler.HEIGHT * fsc).toInt() - px(6))
            if (la > 0 && t.events.none { it.startsWith("1:hit") }) g.drawString("STALL −$la", xa, sy)
            if (lb > 0 && t.events.none { it.startsWith("0:hit") }) g.drawString("STALL −$lb", xb, sy)
        }

        // sparks
        for (sp in sparks) {
            g.color = Color(sp.c.red, sp.c.green, sp.c.blue, (255 * min(1.0, sp.life / 20.0)).toInt())
            val r = max(2, (6 * s * sp.life / 30.0).toInt())
            g.fillOval(sp.x.toInt() - r, sp.y.toInt() - r, 2 * r, 2 * r)
        }
        // event word: punches in big, settles, fades
        val p = pop
        if (p != null && popFrames < 24 && i - popTick in 0..1) {   // 0.4 s: an old HIT must not hang over the next ticks' SHIELD/SHIELD (review r3)
            val k = min(1.0, popFrames / 8.0)
            val scale = 1.7 - 0.7 * (1 - (1 - k) * (1 - k))
            val alpha = if (popFrames < 16) 1f else (1f - (popFrames - 16) / 8f).coerceIn(0f, 1f)
            g.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha)
            val wy = floorY - (Brawler.HEIGHT * fsc).toInt() + px(6)   // just above the heads, never on the faces
            // never over the hp bars: in the real IDE frame (-Daor.frame=ide) the arena is lower and PARRY covered the hp numbers (08.12 run30)
            val room = (wy - px(150)).coerceAtLeast(px(48))   // up to just under the hp bars (barY 112 + barH 30), never smaller than 48 px
            g.font = Booth.mono(Font.BOLD, (px(76) * scale).toFloat())
            if (g.fontMetrics.ascent > room) g.font = g.font.deriveFont(g.font.size2D * room / g.fontMetrics.ascent)
            // the replay's title starts top-left at the same height: BLOCKED −3 covered the last letter of the name (21.12), so there
            // the word starts after the title, and a long one (SUDDEN DEATH · NO BLOCKING) shrinks to what is left of the island
            val title = if (replay == null) 0 else ax + px(40) + g.getFontMetrics(Booth.mono(Font.BOLD, px(40).toFloat())).stringWidth(replayLabel)
            if (title > 0) (ax + aw - title - px(48)).let { free ->
                if (g.fontMetrics.stringWidth(p.first) > free) g.font = g.font.deriveFont(g.font.size2D * free / g.fontMetrics.stringWidth(p.first)) }
            val ww = g.fontMetrics.stringWidth(p.first)
            var wx = (xa + block + xb) / 2 - ww / 2
            if (title > 0) { wx = wx.coerceAtMost(ax + aw - px(24) - ww).coerceAtLeast(title + px(24)); lastPop = Triple(title, wx, wx + ww) }
            val r0 = g.transform
            g.rotate(Math.toRadians(-3.0), wx.toDouble(), wy.toDouble())
            g.color = Color(0, 0, 0, 220); g.drawString(p.first, wx + px(6), wy + px(6))
            g.color = p.second; g.drawString(p.first, wx, wy)
            g.transform = r0
            g.composite = AlphaComposite.SrcOver
        }
        // what fired, under the track, in each fighter's colour, and whose line it is (film review r11: "· ZOE" reads at 480p,
        // her chip in the code pane does not); each label keeps to its fighter's half, the action gives way, never the name
        g.font = Booth.mono(Font.BOLD, px(40).toFloat())   // review r8: 40 px to read it from 2 m
        val half = aw / 2 - px(40) - px(24)
        val fa = FiredLabel.fit(acts.aLine, acts.aact, FiredLabel.author(acts.aLine, firedByA), half) { g.fontMetrics.stringWidth(it) }
        val fb = FiredLabel.fit(acts.bLine, acts.bact, FiredLabel.author(acts.bLine, firedByB), half) { g.fontMetrics.stringWidth(it) }
        lastFired = fa to fb
        g.color = Booth.GOLD; g.drawString(fa, ax + px(40), floorY + px(44))
        g.color = Booth.CORAL; g.drawString(fb, ax + aw - px(40) - g.fontMetrics.stringWidth(fb), floorY + px(44))

        if (replay != null) {   // ADV-WOW-7: say it is a replay, so no one reads it as a new fight
            // r10b 03 ADV-03-7: after a new title the header crowns the winner in gold while the gold fighter in the replay is the
            // old champion; each name in the label takes its fighter's colour (left gold, right coral), so "IVY vs SAM" reads as who is who
            g.font = Booth.mono(Font.BOLD, px(40).toFloat())
            val m = Regex("^(.*?)(\\S+) vs (\\S+)$").find(replayLabel)
            if (m == null) { g.color = Booth.GOLD; g.drawString(replayLabel, ax + px(40), ay + px(60)) }
            else { var x = ax + px(40)
                for ((t, col) in listOf(m.groupValues[1] to Booth.TEXT, m.groupValues[2] to Booth.GOLD, " vs " to Booth.TEXT, m.groupValues[3] to Booth.CORAL)) {
                    g.color = col; g.drawString(t, x, ay + px(60)); x += g.fontMetrics.stringWidth(t) } }
        }
        drawFlash(g, ax, ay, aw, ah)
        g.dispose()
    }

    /** The two keys, big, either side of the title: the one instruction a passer-by needs (review r3, 2-m test). */
    private fun drawKeys(g: Graphics2D, title: String, baseline: Int, px: (Int) -> Int, cx: Int = width / 2) {
        val bw = g.fontMetrics.stringWidth(title); val key = px(110); val ky = baseline - g.fontMetrics.ascent / 2 - key / 2 - px(6)
        for ((k, kx) in listOf("A" to cx - bw / 2 - key - px(48), "B" to cx + bw / 2 + px(48))) {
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

    /** One brawler with its action word beside it. [x] is the left of its [block]-wide slot, [floor] its feet. */
    private fun fighter(g: Graphics2D, x: Int, floor: Int, block: Int, fsc: Double, c: Color, act: String, pose: String, left: Boolean, s: Double, squash: Double = 0.0, roll: Double = 0.0, crownLeaves: Boolean = false, antenna: Boolean = true) {
        val feet = x + block / 2.0
        Brawler.draw(g, pose, champ = left, tag = if (left) "" else challJersey, x = feet, floor = floor.toDouble(), sc = fsc, mirror = !left, squash = squash, roll = roll, crownLeaves = crownLeaves, antenna = antenna)
        if (pose == "ko") return
        val word = act.uppercase()
        g.font = Booth.mono(Font.BOLD, (48 * s).toFloat()); g.color = c
        val w = g.fontMetrics.stringWidth(word); val reach = (178 * fsc).toInt()   // past the glove of an attack
        g.drawString(word, if (left) (feet - reach - w).toInt() else (feet + reach).toInt(), floor - (110 * fsc).toInt())
    }
    /** r10c 03 ADV-03-6 ("a grey void behind the fighters", checklist e): a ring and a room, kept dim so the fighters, words and
     *  tracers stay the brightest things. A mat under the floor line, three ropes with corner posts, a strip of crowd heads along
     *  the bottom edge, and today's champions as pennants in the top-left corner, the holder in gold. */
    private fun dressRing(g: Graphics2D, ax: Int, ay: Int, aw: Int, ah: Int, floorY: Int, px: (Int) -> Int) {
        val g2 = g.create() as Graphics2D
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.clip(RoundRectangle2D.Double(ax.toDouble(), ay.toDouble(), aw.toDouble(), ah.toDouble(), px(20).toDouble(), px(20).toDouble()))
            val bottom = ay + ah
            // the mat: from the floor line to the island's bottom edge, a shade lighter than the island
            g2.paint = java.awt.GradientPaint(0f, floorY.toFloat(), Color(0x262A33), 0f, bottom.toFloat(), Color(0x1D2027))
            g2.fillRect(ax + px(24), floorY, aw - px(48), bottom - floorY - px(10))
            // crowd: heads and shoulders along the bottom edge, in front of the mat, very dim
            g2.color = Color(0x15171C)
            var x = ax + px(30); var k = 0
            while (x < ax + aw - px(30)) {
                val r = px(if (k % 3 == 0) 15 else 13); val hy = bottom - px(26) + (if (k % 2 == 0) 0 else px(4))
                g2.fillOval(x - r, hy - r, 2 * r, 2 * r); g2.fillRoundRect(x - r - px(8), hy + r - px(4), 2 * r + px(16), px(30), px(16), px(16))
                x += px(46); k++
            }
            // ropes and corner posts
            val l = ax + px(60); val r = ax + aw - px(60)
            val ropes = listOf(floorY - px(70), floorY - px(130), floorY - px(190)).filter { it > ay + px(70) }
            g2.stroke = BasicStroke(px(3).toFloat(), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            ropes.forEachIndexed { i, y -> g2.color = if (i == 0) Color(0x3A2A2E) else Color(0x2C2F38); g2.drawLine(l, y, r, y) }
            g2.color = Color(0x2C2F38)
            for (px0 in listOf(l, r)) g2.fillRoundRect(px0 - px(6), (ropes.lastOrNull() ?: floorY) - px(14), px(12), floorY - (ropes.lastOrNull() ?: floorY) + px(14), px(6), px(6))
            // today's champions: pennants across the top of the island, oldest on the left, the holder last and gold
            // top-left, never centred: the event word (HIT −10) is drawn centred over the heads (fix_run15: KAI sat inside it)
            // not under a WATCH / REPLAY title, which starts in the same corner
            val names = if (replay == null) lineage.takeLast(5) else emptyList()
            if (names.isNotEmpty()) {
                val pw = px(74); val ph = px(54); val gap = px(16); val total = names.size * pw + (names.size - 1) * gap
                var px1 = ax + px(24); val top = ay + px(10)
                g2.font = Booth.mono(Font.BOLD, px(18).toFloat())
                names.forEachIndexed { i, n ->
                    val holder = i == names.lastIndex
                    val flag = java.awt.geom.Path2D.Double().apply { moveTo(px1.toDouble(), top.toDouble()); lineTo((px1 + pw).toDouble(), top.toDouble())
                        lineTo((px1 + pw).toDouble(), (top + ph).toDouble()); lineTo((px1 + pw / 2).toDouble(), (top + ph - px(14)).toDouble()); lineTo(px1.toDouble(), (top + ph).toDouble()); closePath() }
                    g2.color = if (holder) Color(0x4A3D1E) else Color(0x23262E); g2.fill(flag)
                    g2.color = if (holder) Booth.GOLD else Color(0x6B7080)
                    val t = n.take(3); g2.drawString(t, px1 + (pw - g2.fontMetrics.stringWidth(t)) / 2, top + px(26))
                    px1 += pw + gap
                }
            }
        } finally { g2.dispose() }
    }
}
