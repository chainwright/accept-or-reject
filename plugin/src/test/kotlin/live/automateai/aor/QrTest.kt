package live.automateai.aor

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QrTest {
    private val bot = """// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && enemy.cooldown < 1 && me.dodgeCooldown < 1 ? 'dodge' : // Dodge when the nearby enemy is ready to attack.
    me.near && me.cooldown < 1 ? 'attack' : // Attack up close whenever attack is ready to strike first.
    me.near && me.dodgeCooldown < 1 ? 'dodge' : // Dodge ready enemy attacks to evade damage and strike harder next.
    me.near && me.cooldown > 0 ? 'shield' : // Block attacks while waiting for the next strike.
    me.near && me.cooldown < 1 ? 'attack' : // Attack immediately when close and ready to strike first.
    me.near && enemy.cooldown < 1 ? 'shield' : // Raise shield when the enemy is close and ready to strike.
    me.near && me.cooldown < 1 ? 'attack' : // Strike whenever weapon is ready before the enemy can react.
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge ready enemy attacks up close to counter strike harder.
    me.near && me.cooldown < 1 ? 'attack' : // Attack immediately when in range whenever weapon is ready.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
"""

    @Test fun shortAndStillTheSameCode() {
        val t = Qr.botText(9, "B", "Dodge when the nearby enemy is ready to attack.", bot)
        assertTrue("length ${t.length}: $t", t.length < 520)   // 486 for this 11-branch bot: text QR is dense by nature (77x77); a URL QR would need hosting
        assertTrue(t, t.contains("me.near&&enemy.cooldown<1&&me.dodgeCooldown<1?'dodge':"))
        assertTrue(t, t.contains("function move(me,enemy){"))   // 'function move' keeps its space
        assertTrue(t, t.endsWith("module.exports={move};"))
    }

    @Test fun decodesBack() {
        val t = Qr.botText(9, "B", "Dodge when the nearby enemy is ready to attack.", bot)
        val img = Qr.of(t)!!
        val big = java.awt.image.BufferedImage(img.width * 4 + 40, img.height * 4 + 40, java.awt.image.BufferedImage.TYPE_INT_RGB).apply {
            val g = createGraphics(); g.color = java.awt.Color.WHITE; g.fillRect(0, 0, width, height); g.drawImage(img, 20, 20, img.width * 4, img.height * 4, null); g.dispose()
        }
        val px = big.getRGB(0, 0, big.width, big.height, null, 0, big.width)
        val r = MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(big.width, big.height, px))), mapOf(DecodeHintType.TRY_HARDER to true))
        assertEquals(t, r.text)
        println("QR ${img.width}x${img.height} modules for ${t.length} chars")
    }

    @Test fun changeIsShortWithBigModules() {
        val t = Qr.change(9, "B", "Dodge when the nearby enemy is ready to attack.", "    me.near && enemy.cooldown < 1 && me.dodgeCooldown < 1 ? 'dodge' : // Dodge when the nearby enemy is ready to attack.")
        assertTrue("length ${t.length}: $t", t.length <= 160)
        val img = Qr.of(t)!!
        assertTrue("modules ${img.width}", img.width <= 45)   // ~ version 6-7: at 300 px on screen that is >= 6.5 px per module
        println("QR change ${img.width}x${img.height} for ${t.length} chars: $t")
    }

    @Test fun cardKeepsTheBudgetWithTodayCounts() {   // review r8 collectible: x= visitor today, t= title of the day
        val u = Qr.card(123, "VISITOR 123", "B", "Dodge when the nearby enemy is ready to attack.", "me.near && enemy.cooldown < 1 && me.dodgeCooldown < 1 ? 'dodge' :",
            "won", 0, 148, "VISITOR 122", "LIVE", 31, "261209", today = 123, titleToday = 17)
        assertTrue("bytes ${u.toByteArray().size}: $u", u.toByteArray().size <= Qr.MAX_URL)
        assertTrue(u, u.contains("&x=123&t=17&c="))
    }
}
