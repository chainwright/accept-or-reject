package live.automateai.aor

import java.awt.AlphaComposite
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.RadialGradientPaint
import java.awt.Shape
import java.awt.geom.Ellipse2D
import java.awt.geom.GeneralPath
import java.awt.geom.Line2D
import java.awt.geom.Point2D
import java.awt.geom.RoundRectangle2D

/**
 * The two fighters, direction B "Title Fight" (design study fighters_r1): a heavy gold champion with a crown and a title
 * belt, a lanky coral challenger with an antenna and the visitor's tag on the jersey. Faces are visors whose eyes change with
 * the pose. A port of the fighter sketches brawler(): the same numbers, one Java2D call per SVG shape.
 *
 * Units: the fighter stands with its feet centre at (0, 0), y up is negative, about 280 units tall; [draw] scales and places it.
 */
object Brawler {
    class Pal(c: Int, d: Int, k: Int, l: Int) { val c = Color(c); val d = Color(d); val k = Color(k); val l = Color(l) }
    val GOLD = Pal(0xF5C451, 0xC9982E, 0x5E4511, 0xFFE6A3)
    val CORAL = Pal(0xFF6A5C, 0xC9453A, 0x5C1B16, 0xFFC0B8)
    private val INK = Color(0x121318)
    private val WHITE = Color(0xF3F4F6)

    /** Units above the feet: how tall the tallest pose is with its crown or antenna. */
    const val HEIGHT = 280.0
    /** Where the beam lands (the belt plate or the jersey), units above the feet. */
    fun chestY(champ: Boolean) = if (champ) 84.0 else 96.0

    /** The pose for an arena action; "hit" and "ko" come from the fight's events and hp. */
    fun pose(act: String?): String = when (act) { "forward", "retreat", "attack", "shield", "dodge" -> act; else -> "idle" }

    /**
     * Draws one fighter with its feet centre at ([x], [floor]), [sc] pixels per unit, facing right unless [mirror].
     * The tag on the challenger's jersey is never mirrored.
     */
    fun draw(g0: Graphics2D, pose: String, champ: Boolean, tag: String, x: Double, floor: Double, sc: Double, mirror: Boolean, squash: Double = 0.0, roll: Double = 0.0,
             /** r10c 03 ADV-03-5: the crown leaves this champion (KO'd, or standing on a title on points) for the challenger (the arena draws it in flight) */ crownLeaves: Boolean = false,
             /** the challenger under a landing crown: no antenna poking through it */ antenna: Boolean = true) {
        val p = if (champ) GOLD else CORAL
        // a collapsed arena (a tool window a few px high, run 19.12 wall_run1) gives sc ≈ 0: RadialGradientPaint throws on radius 0
        // and the EDT exception stopped the dev autoplay's shots. Nothing to draw at that size.
        if (sc * 190 < 1.0) return
        val g = g0.create() as Graphics2D
        try {
            g.translate(x, floor)
            // the spot of light under the fighter and its shadow, never mirrored
            val sy = g.transform
            g.translate(0.0, -6 * sc); g.scale(1.0, 46.0 / 190.0)
            g.paint = RadialGradientPaint(Point2D.Double(0.0, 0.0), (190 * sc).toFloat(), floatArrayOf(0f, 1f),
                arrayOf(Color(p.c.red, p.c.green, p.c.blue, 107), Color(p.c.red, p.c.green, p.c.blue, 0)))
            g.fill(Ellipse2D.Double(-190 * sc, -190 * sc, 380 * sc, 380 * sc)); g.transform = sy
            g.color = Color(0, 0, 0, 128); g.fill(Ellipse2D.Double(-80 * sc, -11 * sc, 160 * sc, 22 * sc))
            g.scale(if (mirror) -sc else sc, sc)
            if (squash > 0) g.scale(1 + 0.10 * squash, 1 - 0.10 * squash)   // a blow lands: the body squashes and springs back over the tick
            if (pose == "ko") ko(g, p, champ && !crownLeaves, tag, mirror, roll, champ) else stand(g, pose, p, champ, tag, mirror, crowned = champ && !crownLeaves, antenna = antenna)
        } finally { g.dispose() }
    }

    // ---------------------------------------------------------------------------------------------------- shapes (SVG → Java2D)
    private fun rr(x: Double, y: Double, w: Double, h: Double, r: Double) = RoundRectangle2D.Double(x, y, w, h, 2 * r, 2 * r)
    private fun ell(cx: Double, cy: Double, rx: Double, ry: Double) = Ellipse2D.Double(cx - rx, cy - ry, 2 * rx, 2 * ry)
    private fun fill(g: Graphics2D, s: Shape, c: Color) { g.color = c; g.fill(s) }
    private fun line(g: Graphics2D, s: Shape, c: Color, w: Double, alpha: Float = 1f) {
        val a = g.composite
        if (alpha < 1f) g.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha)
        g.color = c; g.stroke = BasicStroke(w.toFloat(), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND); g.draw(s)
        g.composite = a
    }
    private inline fun rotated(g: Graphics2D, deg: Double, cx: Double, cy: Double, block: () -> Unit) {
        val t = g.transform; g.rotate(Math.toRadians(deg), cx, cy); block(); g.transform = t
    }
    private inline fun alpha(g: Graphics2D, a: Float, block: () -> Unit) {
        val c = g.composite; g.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a); block(); g.composite = c
    }
    private fun path(vararg pts: Double): GeneralPath = GeneralPath().apply {
        moveTo(pts[0], pts[1]); var i = 2; while (i < pts.size) { lineTo(pts[i], pts[i + 1]); i += 2 }; closePath()
    }
    private fun star(cx: Double, cy: Double, r1: Double, r2: Double, n: Int): GeneralPath = GeneralPath().apply {
        for (i in 0 until n * 2) {
            val r = if (i % 2 == 1) r2 else r1; val a = Math.PI * i / n - Math.PI / 2
            if (i == 0) moveTo(cx + r * Math.cos(a), cy + r * Math.sin(a)) else lineTo(cx + r * Math.cos(a), cy + r * Math.sin(a))
        }
        closePath()
    }
    /** r10c 03 ADV-03-5: the crown on its own, centred at ([x], [y]) in pixels, [sc] px per unit, turned [deg] degrees */
    fun crownAt(g0: Graphics2D, x: Double, y: Double, sc: Double, deg: Double) {
        val g = g0.create() as Graphics2D
        try { g.translate(x, y); g.scale(sc, sc); g.rotate(Math.toRadians(deg)); crown(g, 0.0, -18.0, 66.0, 36.0, GOLD) } finally { g.dispose() }
    }
    private fun crown(g: Graphics2D, cx: Double, top: Double, w: Double, h: Double, p: Pal) {
        val x0 = cx - w / 2; val x1 = cx + w / 2; val b = top + h
        val s = path(x0, b, x0 - 2, top + h * .25, cx - w * .25, top + h * .6, cx, top, cx + w * .25, top + h * .6, x1 + 2, top + h * .25, x1, b)
        fill(g, s, p.c); line(g, s, p.k, 3.0)
    }
    private fun xEye(g: Graphics2D, x: Double, y: Double, r: Double, c: Color) {
        line(g, Line2D.Double(x - r, y - r, x + r, y + r), c, 6.0); line(g, Line2D.Double(x + r, y - r, x - r, y + r), c, 6.0)
    }
    private fun speed(g: Graphics2D, x: Double, y: Double, n: Int, len: Double, gap: Double, c: Color) {
        for (i in 0 until n) line(g, Line2D.Double(x, y + i * gap, x - len + i * 14, y + i * gap), c, 5.0, .55f)
    }
    /** text that reads left to right even when the fighter is mirrored */
    private fun tagText(g: Graphics2D, s: String, cx: Double, baseline: Double, size: Float, c: Color, mirror: Boolean) {
        val t = g.transform
        g.translate(cx, baseline); if (mirror) g.scale(-1.0, 1.0)
        g.font = Booth.mono(Font.BOLD, size); g.color = c
        g.drawString(s, (-g.fontMetrics.stringWidth(s) / 2.0).toFloat(), 0f)
        g.transform = t
    }
    private fun bodyPaint(p: Pal, top: Double, h: Double) =
        LinearGradientPaint(0f, top.toFloat(), 0f, (top + h).toFloat(), floatArrayOf(0f, .35f, 1f), arrayOf(p.l, p.c, p.d))

    // ---------------------------------------------------------------------------------------------------- standing poses
    private fun stand(g: Graphics2D, pose: String, p: Pal, ch: Boolean, tag: String, mirror: Boolean, crowned: Boolean = ch, antenna: Boolean = true) {
        val L = if (ch) 50.0 else 62.0; val W = if (ch) 160.0 else 118.0; val H = if (ch) 170.0 else 178.0
        val top = -L - H + 6; val rad = if (ch) 56.0 else 42.0
        val lean = when (pose) { "forward" -> 8.0; "retreat" -> -8.0; "attack" -> 12.0; "shield" -> -2.0; "dodge" -> -20.0; "hit" -> -15.0; else -> 0.0 }
        val shift = when (pose) { "dodge" -> -24.0; "hit" -> -14.0; "retreat" -> -6.0; else -> 0.0 }
        val legs = when (pose) { "forward" -> -18.0 to 16.0; "retreat" -> 16.0 to -18.0; "attack" -> -22.0 to 12.0; "dodge" -> 16.0 to -6.0; "hit" -> 18.0 to -4.0; else -> 0.0 to 0.0 }
        val lx = if (ch) 34.0 else 26.0
        val gr = if (ch) 31.0 else 26.0; val shX = W / 2 - 22; val shY = top + 92
        val gl = when (pose) {
            "forward" -> doubleArrayOf(W / 2 + 4, top + 74, W / 2 + 30, top + 114)
            "retreat" -> doubleArrayOf(W / 2 - 4, top + 56, W / 2 + 22, top + 96)
            "attack" -> doubleArrayOf(W / 2 - 2, top + 62, W / 2 + 128, top + 82)
            "shield" -> doubleArrayOf(W / 2 + 14, top + 40, W / 2 + 18, top + 98)
            "dodge" -> doubleArrayOf(W / 2 - 18, top + 50, W / 2 + 6, top + 96)
            "hit" -> doubleArrayOf(W / 2 - 40, top - 4, W / 2 + 30, top + 150)
            else -> doubleArrayOf(W / 2 - 6, top + 80, W / 2 + 18, top + 118)
        }
        fun glove(x: Double, y: Double, back: Boolean) {
            line(g, Line2D.Double(if (back) shX - 30 else shX, shY, x, y), p.d, 18.0)
            val e = ell(x, y, gr, gr * .92); fill(g, e, if (back) p.d else p.l); line(g, e, p.d, 4.0)
        }
        fun legsAndBody() {
            for ((x, a) in listOf(-lx to legs.first, lx to legs.second)) rotated(g, a, x, -L) { fill(g, rr(x - 14, -L, 28.0, L + 2, 13.0), p.d) }
            val t = g.transform
            g.translate(shift, 0.0); g.rotate(Math.toRadians(lean), 0.0, -L)
            glove(gl[0] - 8, gl[1], true)
            g.paint = bodyPaint(p, top, H); g.fill(rr(-W / 2, top, W, H, rad))
            if (ch) {   // the title belt
                fill(g, rr(-W / 2 - 3, top + H - 52, W + 6, 24.0, 9.0), p.k)
                val plate = ell(8.0, top + H - 40, 28.0, 18.0); fill(g, plate, p.l); line(g, plate, p.d, 4.0)
            } else tagText(g, tag, 6.0, top + H - 22, 42f, p.k, mirror)   // the jersey: the visitor's tag
            // visor face, eyes by pose
            val vx = -W / 2 + 22; val vy = top + 22; val vw = W - 30; val vh = 66.0
            fill(g, rr(vx, vy, vw, vh, 28.0), INK)
            val ex1 = vx + vw * .38; val ex2 = vx + vw * .74; val ey = vy + vh / 2
            when (pose) {
                "hit" -> { val s = GeneralPath(); s.moveTo(ex1 - 9, ey - 10); s.lineTo(ex1 + 7, ey); s.lineTo(ex1 - 9, ey + 10)
                           s.moveTo(ex2 + 9, ey - 10); s.lineTo(ex2 - 7, ey); s.lineTo(ex2 + 9, ey + 10); line(g, s, p.l, 6.0) }
                "attack", "forward" -> {   // angry slits
                    val s = GeneralPath()
                    s.moveTo(ex1 - 11, ey - 8); s.lineTo(ex1 + 11, ey - 2); s.lineTo(ex1 + 11, ey + 10); s.quadTo(ex1, ey + 16, ex1 - 11, ey + 8); s.closePath()
                    s.moveTo(ex2 - 11, ey - 2); s.lineTo(ex2 + 11, ey - 8); s.lineTo(ex2 + 11, ey + 8); s.quadTo(ex2, ey + 16, ex2 - 11, ey + 10); s.closePath()
                    fill(g, s, p.l)
                }
                "shield" -> { fill(g, rr(ex1 - 11, ey - 3, 22.0, 8.0, 4.0), p.l); fill(g, rr(ex2 - 11, ey - 3, 22.0, 8.0, 4.0), p.l) }
                else -> { val look = if (pose == "dodge") 5.0 else 0.0; fill(g, ell(ex1 + look, ey, 10.0, 14.0), p.l); fill(g, ell(ex2 + look, ey, 10.0, 14.0), p.l) }
            }
            if (crowned) rotated(g, if (pose == "hit") -24.0 else -8.0, 0.0, top) { crown(g, -4.0, top - 34, 66.0, 36.0, p) }
            else if (!ch && antenna) { fill(g, rr(-W / 2 + 30, top - 30, 6.0, 32.0, 3.0), p.d); fill(g, ell(-W / 2 + 33, top - 34, 9.0, 9.0), p.l) }
            glove(gl[2], gl[3], false)
            if (pose == "shield") {
                val a = GeneralPath(); a.moveTo(W / 2 + 56, top - 6); a.quadTo(W / 2 + 92, top + H / 2, W / 2 + 56, top + H + 30); line(g, a, p.c, 9.0, .9f)
                val b = GeneralPath(); b.moveTo(W / 2 + 76, top + 10); b.quadTo(W / 2 + 106, top + H / 2, W / 2 + 76, top + H + 14); line(g, b, p.c, 5.0, .4f)
            }
            g.transform = t
        }
        if (pose == "dodge") {   // an afterimage where it stood, the fighter itself a little see-through
            alpha(g, .22f) { val t = g.transform; g.translate(44.0, 0.0); line(g, rr(-W / 2, top, W, H, rad), p.c, 4.0); g.transform = t }
            alpha(g, .8f) { legsAndBody() }
        } else legsAndBody()
        when (pose) {
            "forward" -> speed(g, -W / 2 - 24, top + 40, 3, 60.0, 36.0, p.c)
            "retreat" -> speed(g, W / 2 + 70, top + 40, 3, -60.0, 36.0, p.c)
            "attack" -> speed(g, W / 2 + 80, top + 64, 2, 60.0, 34.0, p.c)
            "hit" -> fill(g, star(W / 2 + 20, top + 40, 36.0, 14.0, 7), WHITE)
        }
    }

    // ---------------------------------------------------------------------------------------------------- KO: flat on its back
    private fun ko(g: Graphics2D, p: Pal, ch: Boolean, tag: String, mirror: Boolean, roll: Double = 0.0, body: Boolean = ch) {
        // [body]: the champion's build; [ch]: it still has its crown (false while the crown flies to the challenger)
        val L = if (body) 50.0 else 62.0; val W = if (body) 160.0 else 118.0; val H = if (body) 170.0 else 178.0
        val top = -L - H + 6; val rad = if (body) 56.0 else 42.0
        val t = g.transform
        g.translate((L + H) / 2, -W / 2 - 4); g.rotate(Math.toRadians(-90.0))
        rotated(g, -30.0, -20.0, -L) { fill(g, rr(-34.0, -L, 28.0, L + 2, 13.0), p.d) }
        rotated(g, -62.0, 22.0, -L) { fill(g, rr(8.0, -L, 28.0, L + 2, 13.0), p.d) }
        g.paint = bodyPaint(p, top, H); g.fill(rr(-W / 2, top, W, H, rad))
        if (body) fill(g, rr(-W / 2 - 3, top + H - 52, W + 6, 24.0, 9.0), p.k) else tagText(g, tag, 6.0, top + H - 22, 42f, p.k, mirror)
        val vx = -W / 2 + 22; val vy = top + 22; val vw = W - 30; val vh = 66.0; val ey = vy + vh / 2
        fill(g, rr(vx, vy, vw, vh, 28.0), INK); xEye(g, vx + vw * .38, ey, 9.0, p.l); xEye(g, vx + vw * .74, ey, 9.0, p.l)
        val glove = ell(W / 2 - 10, top + 120, 28.0, 26.0); fill(g, glove, p.l); line(g, glove, p.d, 4.0)
        g.transform = t
        fill(g, star(-40.0, -W - 40, 13.0, 5.0, 5), WHITE); fill(g, star(10.0, -W - 58, 10.0, 4.0, 5), WHITE); fill(g, star(56.0, -W - 36, 12.0, 5.0, 5), WHITE)
        if (ch) {   // the crown rolls off, away from the challenger, over [roll] 0..1 (a 0.9-s KO hold in the arena)
            val e = 1 - (1 - roll) * (1 - roll); val t2 = g.transform
            g.translate(130.0 * e, 0.0); rotated(g, 26.0 + 300.0 * e, 200.0, -24.0) { crown(g, 200.0, -50.0, 58.0, 32.0, p) }; g.transform = t2
        }
    }
}
