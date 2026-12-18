package live.automateai.aor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Font
import java.awt.image.BufferedImage

/** live run 18.12: the name plate over bot.js filled the 1920-px pane to the last pixel at "2 lines picked by 2 fans · defended ×2 ·
 *  tired −16 hp"; one more title or a 1222-px screen and the label was cut with "…". */
class ChampTitleTest {
    private val fm = BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB).createGraphics().getFontMetrics(Booth.mono(Font.BOLD, 22f))
    private fun w(s: String) = fm.stringWidth(s)

    @Test fun wholeWhenItFits() {
        val v = ChampTitle.variants("TOM", "4 lines picked by 4 fans", "new title")
        assertEquals("♛ TOM · champion · 4 lines picked by 4 fans · new title", ChampTitle.pick(v, 2000, ::w))
    }

    /** pane rooms: 1920 frame ≈ 920 px, 1222 frame ≈ 570 px (half the width, minus the 8-px border and 12-px label insets) */
    @Test fun aLongReignFitsAndKeepsTheFansCredit() {
        val v = ChampTitle.variants("DAN", "4 lines picked by 4 fans", "defended ×12 · tired −96 hp")
        for (room in listOf(920, 570)) {
            val t = ChampTitle.pick(v, room, ::w)
            assertTrue("$room: '$t' is ${w(t)} px", w(t) <= room)
            assertTrue("$room: '$t' lost the fans' credit", t.contains("4 lines picked by 4 fans"))
        }
        assertEquals("♛ DAN · 4 lines picked by 4 fans · defended ×12 · tired −96 hp", ChampTitle.pick(v, 920, ::w))
    }

    @Test fun starterWithoutCredit() =
        assertEquals(listOf("♛ KAI · champion · starter bot · 0 defended", "♛ KAI · starter bot · 0 defended", "♛ KAI · starter bot", "♛ KAI"),
            ChampTitle.variants("KAI", "", "starter bot · 0 defended"))
}
