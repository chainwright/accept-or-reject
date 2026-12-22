package live.automateai.aor

import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** READ THE CHAMP (review r9 P0 "the pick is a guess"): the offer screen names the champion's habit in gold and tags each
 *  option with what it does in that moment. The longest habit and tags must stay on screen at every booth width. */
class ChoiceHabitTest {
    private val longest = "{who} DODGES WHEN YOU'RE CLOSE AND READY TO SWING"   // the longest MOMENTS × VERB sentence (lane.js)
    private val tagA = "WHEN {who} BACKS OFF: YOU BACK OFF"
    private val tagB = "WHEN {who} STEPS IN: YOU STEP IN"

    private fun shot(w: Int, h: Int, c: ArenaPanel.Choice): BufferedImage {
        ResultCardFitTest.family
        val p = ArenaPanel().apply { setSize(w, h); choice = c }
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics(); p.paint(g); g.dispose()
        (System.getenv("AOR_TEST_SHOTS")?.let(::File) ?: File("build/aor-test-shots").takeIf { it.isDirectory })
            ?.let { d -> d.mkdirs(); ImageIO.write(img, "png", File(d, "choice_habit_$w.png")) }
        return img
    }

    private fun gold(rgb: Int): Boolean {   // Booth.GOLD 0xF5C451 and its anti-aliased edge on the dark stage
        val r = rgb shr 16 and 0xFF; val g = rgb shr 8 and 0xFF; val b = rgb and 0xFF
        return r > 150 && g > 100 && b < 120 && r - b > 90
    }

    @Test fun habitAndTagsStayInsideTheirPlaces() {
        for ((w, h) in listOf(1920 to 514, 1834 to 490, 1222 to 327)) {
            val img = shot(w, h, ArenaPanel.Choice("MAX", "Dodge when the champion is close and ready to strike.",
                "Step back when near and the enemy guard is broken.", "NO CODING · Junie wrote both just now · both tried 5× on MAX", 100,
                habit = longest, tagA = tagA, tagB = tagB))
            val s = (w / 1920.0).coerceIn(0.5, 2.0); fun px(v: Int) = (v * s).toInt()
            val pad = px(24); val numX = w - pad - px(220); val top = px(192)
            var head = 0; var tags = 0
            for (y in 0 until h) for (x in 0 until w) if (gold(img.getRGB(x, y))) {
                if (y < top) { head++; assertTrue("habit runs into the countdown at $w: x=$x y=$y", x < numX) }
                else tags++
            }
            assertTrue("habit drawn in gold at $w", head > 200)
            assertTrue("tags drawn in gold at $w", tags > 200)
            // each tag inside its own card: nothing gold past card B's right edge or in the gap between the cards
            val cw = (w - 2 * pad - px(24)) / 2
            for (y in top until h) for (x in listOf(pad + cw + px(4), pad + cw + px(20), w - pad + px(2)).filter { it < w })
                assertTrue("tag leaves its card at $w: x=$x y=$y", !gold(img.getRGB(x, y)))
        }
    }

    /** r10c 03 ADV-03-4: both tags wait for the same moment, so each card's hero is the bare move, inside its card */
    @Test fun sameMomentShowsTheBareMoveBig() {
        val c = ArenaPanel.Choice("KAI", "Dodge when close and the enemy is ready to attack.", "Step forward when close and the enemy can attack.",
            "NO CODING · Junie wrote both just now · both tried 5× on KAI", 100, habit = "{who} SWINGS WHENEVER YOU'RE CLOSE",
            tagA = "WHEN {who} SWINGS: YOU DODGE", tagB = "WHEN {who} SWINGS: YOU STEP IN")
        assertEquals("YOU DODGE", c.move(0)); assertEquals("YOU STEP IN", c.move(1))
        assertNull(ArenaPanel.Choice("MAX", "a", "b", "s", 100, tagA = tagA, tagB = tagB).move(0))   // different moments: tags as before
        for ((w, h) in listOf(1920 to 514, 1222 to 327)) {
            val img = shot(w, h, c)
            val s = (w / 1920.0).coerceIn(0.5, 2.0); fun px(v: Int) = (v * s).toInt()
            val pad = px(24); val top = px(192); val cw = (w - 2 * pad - px(24)) / 2
            var tall = 0; var x0 = -1
            for (y in top until h) { var row = false; for (x in pad until pad + cw) if (gold(img.getRGB(x, y))) { row = true; if (x0 < 0 || x < x0) x0 = x }; if (row) tall++ }
            assertTrue("the move is drawn big at $w (gold rows $tall)", tall >= px(50))
            for (y in top until h) for (x in listOf(pad + cw + px(4), pad + cw + px(20), w - pad + px(2)).filter { it < w })
                assertTrue("the move leaves its card at $w: x=$x y=$y", !gold(img.getRGB(x, y)))
        }
    }

    @Test fun withoutAHabitTheOldHeadStays() {
        val c = ArenaPanel.Choice("MAX", "a", "b", "NO CODING · Junie wrote both", 100)
        assertNull(c.habitLine); assertNull(c.tag(0))
        val img = shot(1834, 490, c)
        var g = 0; for (y in 0 until 192) for (x in 0 until 1834) if (gold(img.getRGB(x, y))) g++
        assertEquals("no gold head without a habit", 0, g)
    }

    @Test fun pairJsonCopyIsRead() {
        val meta = """{ "source": "CACHED", "winrate": { "A": 1, "B": 0 }, "lines": { "A": "x", "B": "y" },
 "habit": { "when": "close", "act": "attack", "share": 1, "ticks": 252, "text": "{who} SWINGS WHENEVER YOU'RE CLOSE" },
 "tags": {
  "A": "WHEN {who} SWINGS: YOU SHIELD",
  "B": "WHEN {who} SWINGS: YOU SWING"
 } }"""
        val (h, a, b) = Engine.readCopy(meta)
        assertEquals("{who} SWINGS WHENEVER YOU'RE CLOSE", h)
        assertEquals("WHEN {who} SWINGS: YOU SHIELD", a); assertEquals("WHEN {who} SWINGS: YOU SWING", b)
        assertEquals(Triple(null, null, null), Engine.readCopy("""{ "source": "AUTO", "winrate": { "A": 1, "B": 0 } }"""))
        val c = ArenaPanel.Choice("LEO", "a", "b", "s", 100, habit = h, tagA = a, tagB = b)
        assertEquals("LEO SWINGS WHENEVER YOU'RE CLOSE", c.habitLine); assertEquals("WHEN LEO SWINGS: YOU SWING", c.tag(1))
    }

    @Test fun conditionsReadFromThePairAndShownAsActionAndWhen() {
        val meta = """{ "source": "LIVE", "conds": { "A": "{who} CAN HIT|DODGE", "B": "YOU CAN HIT|SHIELD" } }"""
        assertEquals("{who} CAN HIT|DODGE" to "YOU CAN HIT|SHIELD", Engine.readConds(meta))
        assertEquals(null to null, Engine.readConds("""{ "source": "AUTO" }"""))
        val c = ArenaPanel.Choice("KAI", "a", "b", "", 100, condA = "{who} CAN HIT|DODGE", condB = "ANY TIME UP CLOSE|SWING")
        assertEquals("YOU DODGE" to "WHEN KAI CAN HIT", c.cond(0))
        assertEquals("YOU SWING" to "ANY TIME UP CLOSE", c.cond(1))
        assertEquals(null, ArenaPanel.Choice("KAI", "a", "b", "", 100).cond(0))
    }

    /** 21.12 cold viewer: on the picked card (mint / violet field) the gold action could not be read; its text is dark now */
    @Test fun pickedCardHasDarkText() {
        val same = arrayOf("WHEN {who} SWINGS: YOU SHIELD", "WHEN {who} SWINGS: YOU SWING")
        for (picked in 1..2) for (mode in 0..2) {   // bare move · action and condition · tag over the sentence
            val c = ArenaPanel.Choice("KAI", "Shields when close and the enemy can strike now.", "Attacks when close and the enemy strikes soon.", "s", 80, picked,
                habit = "{who} SWINGS WHENEVER YOU'RE CLOSE", tagA = if (mode == 2) tagA else same[0], tagB = if (mode == 2) tagB else same[1],
                condA = if (mode == 1) "{who} CAN HIT|SHIELD" else null, condB = if (mode == 1) "{who} IS ABOUT TO HIT|SWING" else null)
            val w = 1920; val img = shot(w, 514, c); val cw = (w - 48 - 24) / 2; val x0 = 24 + (picked - 1) * (cw + 24) + 190
            var light = 0; var dark = 0
            for (y in 200 until 490) for (x in x0 until x0 + cw - 200) { if (gold(img.getRGB(x, y))) light++
                val v = img.getRGB(x, y); if ((v shr 16 and 0xFF) + (v shr 8 and 0xFF) + (v and 0xFF) < 120) dark++ }
            assertEquals("gold left on the picked card $picked, mode $mode", 0, light)
            assertTrue("no dark text on the picked card $picked, mode $mode: $dark", dark > 1500)
        }
    }
}
