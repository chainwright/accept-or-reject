package live.automateai.aor

import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The ready screen between fights (review r9 ADV-03-7: three layouts in one run, 00 / 05 / 10). */
class ReadyLayoutTest {
    private val sub = "PRESS A OR B · AI AGENT JUNIE WROTE 2 CHANGES · ACCEPT ONE"
    private val o = Outcome(3, "DOT", "B", "Attack when near and the enemy has low health.", "me.near && enemy.hp < 41 ? 'attack' :", "lost", 0, 0, "AMY", 1, 8, "7.4",
        "    me.near && me.cooldown < 1 ? 'attack' : // Attack when near and your attack is ready.", "Attack when near and your attack is ready.")

    private fun age(p: ArenaPanel) = ArenaPanel::class.java.getDeclaredField("bannerAge").apply { isAccessible = true }.setInt(p, 200)

    private fun shot(p: ArenaPanel, name: String) {
        val img = BufferedImage(p.width, p.height, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics(); p.paint(g); g.dispose()
        (System.getenv("AOR_TEST_SHOTS")?.let(::File) ?: File("build/aor-test-shots").takeIf { it.isDirectory })?.let { d -> d.mkdirs(); ImageIO.write(img, "png", File(d, "$name.png")) }
    }

    /** state: "first" (no card yet), "corner" (the last fan's card in the corner), "qr" (the card has gone, the plain QR stays) */
    private fun ready(w: Int, h: Int, state: String): ArenaPanel = ArenaPanel().apply {
        ResultCardFitTest.family
        setSize(w, h)
        setHeader(o.holder, o.readyLine(), "NEXT: YOU", "")
        if (state != "first") { qrCaption = o.caption(); qr = Qr.of(o.cardUrl()) }
        if (state == "corner") { card = o.championCard(); pick = o.pickCard() }
        setBanner("BEAT AMY", sub, keys = true)
        stepTwo = "A BACK OFF OR B STEP IN"   // the longest pair of moves (r10b ADV-03-3)
        if (state == "corner") cardToCorner()
        age(this)
    }

    /** One layout: the title with its keys, the sub-line and the steps sit at the same place in every state, left of a fixed
     *  rail; whatever the rail holds stays inside it and off the QR; the brand mark is up between fights. */
    @Test fun oneLayoutInEveryState() {
        for ((w, h) in listOf(1834 to ArenaPanel.resultHeight(1834), 1222 to ArenaPanel.resultHeight(1222), 1834 to 490, 1222 to 327)) {
            val seen = HashMap<String, ArenaPanel.ReadyLayout>()
            for (state in listOf("first", "corner", "qr")) {
                val p = ready(w, h, state); shot(p, "ready_${w}x${h}_$state")
                val r = p.lastReady; assertNotNull("$w×$h $state: no ready layout", r); r!!
                val what = "$w×$h $state"
                for ((n, b) in listOf("title" to r.title, "sub" to r.sub, "steps" to r.strip)) {
                    assertTrue("$what: $n $b runs into the rail ${r.rail}", b.x + b.width <= r.rail.x)
                    assertTrue("$what: $n $b off the left edge", b.x >= 0)
                }
                assertTrue("$what: sub ${r.sub} on the title ${r.title}", r.sub.y >= r.title.y + r.title.height - 2)
                assertTrue("$what: steps ${r.strip} on the sub ${r.sub}", r.strip.y >= r.sub.y + r.sub.height)
                assertTrue("$what: rail ${r.rail} outside the panel", r.rail.x + r.rail.width <= w && r.rail.y + r.rail.height <= h)
                val l = p.lastCardLayout!!
                l.qr?.let { q -> assertTrue("$what: QR $q outside the rail ${r.rail}", r.rail.contains(q))
                    assertEquals("$what: QR not whole px per module", (l.qrModules + 2 * ArenaPanel.QZ) * l.qrModule, q.width) }
                for ((t, b) in l.texts) {
                    assertTrue("$what: '$t' $b outside the rail ${r.rail}", r.rail.contains(b))
                    l.qr?.let { q -> assertTrue("$what: '$t' $b under the QR", !b.intersects(q)) }
                }
                if (state == "corner") assertTrue("$what: the corner card must name ${o.tag}", l.texts.any { o.tag in it.first })
                if (state == "first") assertTrue("$what: the rail must say a card comes: ${l.texts}", l.texts.any { it.first == "YOUR CARD" })
                assertNotNull("$what: no brand mark", p.lastBrand)
                assertTrue("$what: brand ${p.lastBrand} not above the island", p.lastBrand!!.y + p.lastBrand!!.height <= (160 * w / 1920.0).toInt())
                seen[state] = r
            }
            val t0 = seen.getValue("first")
            for ((state, r) in seen) {
                assertEquals("$w×$h $state: the title moved", t0.title, r.title)
                assertEquals("$w×$h $state: the sub-line moved", t0.sub, r.sub)
                assertEquals("$w×$h $state: the steps moved", t0.strip, r.strip)
                assertEquals("$w×$h $state: the rail moved", t0.rail, r.rail)
            }
        }
    }
}
