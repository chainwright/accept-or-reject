package live.automateai.aor

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.awt.image.BufferedImage

/** The visitor takes their bot home: its code (comments dropped) as a QR, offline, no hosting. Phones show it as text to copy. */
object Qr {
    fun botText(visitor: Int, letter: String, why: String, code: String): String {
        // as short as it stays readable: no comments, no indentation, no spaces around operators (08.12: 633 chars did not decode at 1280 px)
        val ops = Regex("""\s*(&&|\|\||[<>]=?|[?:=,(){}+\-*/])\s*""")
        val body = code.lines().map { it.substringBefore("//").trim() }.filter { it.isNotEmpty() }
            .joinToString("\n") { l -> l.replace(Regex("'[^']*'|[^']+")) { m -> if (m.value.startsWith("'")) m.value else m.value.replace(ops, "$1") } }
        return "Accept or Reject #$visitor$letter: $why\n$body"
    }

    /** The visitor's own pick, ~150 bytes, so the QR has big modules (review r3: the whole bot was 85x85 at 2.6 px/module). */
    fun change(visitor: Int, letter: String, why: String, line: String): String {
        val code = line.substringBefore("//").trim().replace(Regex("\\s+"), " ")
        return "Accept or Reject, visitor $visitor, change $letter: $code\n$why".take(200)
    }

    /** The take-home card (review r6, change 5): a static page that draws the visitor's card from the URL fragment.
     *  No server and no personal data: the fragment never reaches the host. Short keys keep the QR large. */
    const val CARD_URL = "https://automate-ai.live/aor/"
    const val MAX_URL = 190
    fun card(visitor: Int, tag: String, letter: String, why: String, line: String, outcome: String, champHp: Int, challHp: Int, rival: String): String {
        val code = line.substringBefore("//").trim().replace(Regex("\\s+"), " ").take(80)
        // encode only what would break the fragment; ' ( ) ? : , stay literal, so the QR stays ~200 bytes (full URL-encoding made it 250)
        fun enc(s: String) = buildString { for (ch in s) append(when {
            ch == ' ' -> "+"; ch in "%&=#+<>\"`" || ch.code > 126 || ch.code < 32 -> java.net.URLEncoder.encode(ch.toString(), Charsets.UTF_8); else -> ch.toString() }) }
        val head = CARD_URL + "#" + listOf("v" to "$visitor", "n" to tag, "k" to letter, "o" to outcome, "s" to "$challHp-$champHp", "r" to rival, "c" to code)
            .joinToString("&") { (k, v) -> "$k=${enc(v)}" }
        // ≤ 190 bytes keeps the QR at version 8 (49 modules); a 269-byte link was version 10 and a camera sim lost it at 300 px.
        // Junie's sentence gets what is left, cut at a word; if nothing is left, the card still shows the pick.
        var w = why.trim()
        while (w.isNotEmpty() && (head + "&w=" + enc(w)).toByteArray().size > MAX_URL) w = w.substringBeforeLast(' ', "").trimEnd(',', ';', ' ')
        return if (w.isEmpty()) head.take(MAX_URL) else head + "&w=" + enc(w)
    }

    fun of(text: String): BufferedImage? = runCatching {
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0,
            mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L, EncodeHintType.MARGIN to 0, EncodeHintType.CHARACTER_SET to "UTF-8"))
        BufferedImage(m.width, m.height, BufferedImage.TYPE_INT_RGB).apply {
            for (x in 0 until m.width) for (y in 0 until m.height) setRGB(x, y, if (m[x, y]) 0x000000 else 0xFFFFFF)
        }
    }.getOrNull()
}
