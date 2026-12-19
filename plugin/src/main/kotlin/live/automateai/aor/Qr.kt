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
    /** [source] AUTO: the arena wrote the pair, not Junie; the card must not say "Junie wrote it" (08.12 bench, offline booth). */
    fun card(visitor: Int, tag: String, letter: String, why: String, line: String, outcome: String, champHp: Int, challHp: Int, rival: String, source: String = "LIVE",
             fired: Int = -1, date: String = "", today: Int = -1, titleToday: Int = -1, dealt: Int = -1, lasted: String = "", commit: String = "", strip: String = "", read: String = "", lesson: String = ""): String {
        // encode only what would break the fragment; ' ( ) ? : , stay literal, so the QR stays ~200 bytes (full URL-encoding made it 250).
        // By code point: one UTF-16 half of an emoji encoded alone became "?" on the phone (08.12 bench).
        fun enc(s: String) = buildString { s.codePoints().forEach { cp -> val ch = String(Character.toChars(cp)); append(when {
            ch == " " -> "+"; cp < 32 || cp > 126 || ch in listOf("%", "&", "=", "#", "+", "<", ">", "\"", "`") -> java.net.URLEncoder.encode(ch, Charsets.UTF_8); else -> ch }) } }
        // no v= (the visitor number) and no p= (the proof strip) since the trading card (review r9 ADV-03-3): the card reads neither,
        // and their 13 bytes go to Junie's sentence, which the budget cut to "Attack…" (fresh-eyes review 18.12, ADV-12-5)
        fun headOf(code: String) = CARD_URL + "#" + (listOf("n" to tag, "k" to letter, "o" to outcome, "s" to "$challHp-$champHp", "r" to rival) +
            (if (source == "AUTO") listOf("j" to "0") else emptyList()) +
            // review r8: the play date (the card showed the phone's day) and the visitor's own fire count, before the sentence budget
            (if (date.isNotEmpty()) listOf("d" to date) else emptyList()) + (if (fired >= 0) listOf("f" to "$fired") else emptyList()) +
            (if (today > 0) listOf("x" to "$today") else emptyList()) + (if (titleToday > 0) listOf("t" to "$titleToday") else emptyList()) +
            (if (dealt >= 0) listOf("g" to "$dealt") else emptyList()) + (if (lasted.isNotEmpty()) listOf("l" to lasted) else emptyList()) +
            // a title's git commit in the booth repo (7 hex), before the sentence budget
            (if (commit.isNotEmpty()) listOf("h" to commit.take(7)) else emptyList()) +
            // READ THE CHAMP on the phone card: "as" = the champion swings, you shield (HabitCopy.code), before the sentence budget
            (if (Regex("[adsfri]{2}").matches(read)) listOf("a" to read) else emptyList()) +
            // r10b ADV-03-1: on a loss, the read that wins in 3–4 characters (HabitCopy.lessonCode), before the sentence budget
            (if (Regex("[adsfri][a-zA-Z]{1,2}[0-5]").matches(lesson)) listOf("e" to lesson) else emptyList()) +
            listOf("c" to code)).joinToString("&") { (k, v) -> "$k=${enc(v)}" }
        // dense code (every & and < is 3 bytes) is shortened by whole characters, never cut inside a %-escape (08.12 bench: head.take(190)
        // left "%2" at the end and the phone showed it raw)
        var code = pack(line.substringBefore("//").trim().replace(Regex("\\s+"), " ").take(80))
        // a cut never leaves half a token: a lone "~" at the end would reach the phone raw
        while (code.isNotEmpty() && headOf(code).toByteArray().size > MAX_URL) code = code.dropLast(1).trimEnd().trimEnd('~')
        val head = headOf(code)
        // ≤ 190 bytes keeps the QR at version 8 (49 modules); a 269-byte link was version 10 and a camera sim lost it at 300 px.
        // Junie's sentence gets what is left, cut at a word; if nothing is left, the card still shows the pick.
        // the cut mark goes in the link as "..." (3 bytes; "…" is 9 once escaped and cost a word: live run 18.12, "Arena: Attack…");
        // the card page draws it as "…"
        val w = sentence(why, mark = "...") { (head + "&w=" + enc(it)).toByteArray().size <= MAX_URL }
        return if (w.isEmpty()) head else head + "&w=" + enc(w)
    }

    /** r10 K6: Junie's sentence was cut on 8 of 8 cards because the code line took ~50 of the 190 bytes ("+%26%26+" alone is 8).
     *  The common pieces of a bot line travel as two-character tokens, which the card page unpacks (card/index.html UNPACK);
     *  a line that already holds a "~" goes as it is. */
    val PACK = listOf(" ? 'attack' :" to "~A", " ? 'shield' :" to "~S", " ? 'dodge' :" to "~D", " ? 'forward' :" to "~F",
        " ? 'retreat' :" to "~R", "me.near && " to "~n", "enemy." to "~e", "me." to "~m", "cooldown" to "~c", "guardBroken" to "~g",
        " < " to "~l", " > " to "~r", " ? '" to "~q", "' :" to "~z")
    fun pack(code: String): String = if (code.contains('~')) code else PACK.fold(code) { c, (from, to) -> c.replace(from, to) }
    fun unpack(code: String): String { val m = PACK.associate { (from, to) -> to[1] to from }
        return Regex("~([a-zA-Z])").replace(code) { r -> m[r.groupValues[1][0]] ?: r.value } }

    /** words that cannot end a cut sentence: "…near and the", "…attack is" read as a misquote (review r9 hound C2) */
    private val DANGLING = setOf("a", "an", "the", "and", "or", "but", "of", "to", "in", "on", "at", "by", "for", "with", "when", "while",
        "if", "than", "before", "after", "is", "are", "was", "has", "have", "can", "its", "your", "their", "his", "her", "my", "enemy's",
        "our", "from", "into", "that", "be")   // live run 18.12: "Retreat when near and our…"

    /** [why] whole if it [fits]; else cut at a word boundary, never after a word that needs the next one, and ended with "…"
     *  so the card says it is cut (review r9: 4 of 6 cards ended mid-phrase, "…the enemy has low"). "" if fewer than two words fit:
     *  a lone "Attack…" under the code line says nothing the code does not (live run 18.12, card 4). [mark] is the cut sign. */
    fun sentence(why: String, mark: String = "…", fits: (String) -> Boolean): String {
        val whole = why.trim()
        if (fits(whole)) return whole
        var w = whole.trimEnd('.', '!', ' ')
        fun tidy(x: String) = x.trimEnd(',', ';', ':', ' ', '.', '-', '·')
        do {
            w = tidy(w.substringBeforeLast(' ', ""))
            while (w.contains(' ') && w.substringAfterLast(' ').lowercase() in DANGLING) w = tidy(w.substringBeforeLast(' '))
            if (w.isNotEmpty() && w.lowercase() in DANGLING) w = ""
        } while (w.isNotEmpty() && !fits("$w$mark"))
        return if (!w.contains(' ')) "" else "$w$mark"
    }

    fun of(text: String): BufferedImage? = runCatching {
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0,
            mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L, EncodeHintType.MARGIN to 0, EncodeHintType.CHARACTER_SET to "UTF-8"))
        BufferedImage(m.width, m.height, BufferedImage.TYPE_INT_RGB).apply {
            for (x in 0 until m.width) for (y in 0 until m.height) setRGB(x, y, if (m[x, y]) 0x000000 else 0xFFFFFF)
        }
    }.getOrNull()
}
