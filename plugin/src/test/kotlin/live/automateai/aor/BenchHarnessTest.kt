package live.automateai.aor

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import org.junit.Test
import java.io.File

/**
 * The Kotlin half of the break-it bench (bench/bench.js runs it with -PaorBenchOut=<file>): classes C (visitor input: tags),
 * D (journal over a long run, from the history.log the node half wrote) and E (QR / card payloads). It records every case
 * as pass/fail in a JSON file and never fails the build itself: open failures belong in the bench table, the regression tests
 * for fixed defects are in BreakBenchRegressionTest. Without the property it does nothing.
 */
class BenchHarnessTest {
    private class Case(val cls: String, val name: String, val ok: Boolean, val why: String = "", val url: String? = null, val expect: Map<String, String> = emptyMap())
    private val cases = mutableListOf<Case>()
    private fun case(cls: String, name: String, why: () -> String?) {
        val w = runCatching(why).getOrElse { "threw ${it.javaClass.simpleName}: ${it.message}" }
        cases += Case(cls, name, w == null, w.orEmpty())
    }

    private fun fragment(url: String): Map<String, String> = url.substringAfter('#').split('&').associate { kv ->
        val k = kv.substringBefore('='); val v = kv.substringAfter('=', "").replace('+', ' ')
        val bytes = java.io.ByteArrayOutputStream(); var i = 0
        while (i < v.length) {
            val c = v[i]
            if (c == '%' && i + 2 < v.length && v.substring(i + 1, i + 3).all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) { bytes.write(v.substring(i + 1, i + 3).toInt(16)); i += 3 }
            else { bytes.write(c.toString().toByteArray(Charsets.UTF_8)); i++ }
        }
        k to bytes.toString(Charsets.UTF_8)
    }

    private fun decode(text: String): String? {
        val img = Qr.of(text) ?: return null
        val big = java.awt.image.BufferedImage(img.width * 4 + 40, img.height * 4 + 40, java.awt.image.BufferedImage.TYPE_INT_RGB).apply {
            val g = createGraphics(); g.color = java.awt.Color.WHITE; g.fillRect(0, 0, width, height); g.drawImage(img, 20, 20, img.width * 4, img.height * 4, null); g.dispose()
        }
        val px = big.getRGB(0, 0, big.width, big.height, null, 0, big.width)
        return runCatching { MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(big.width, big.height, px))), mapOf(DecodeHintType.TRY_HARDER to true)).text }.getOrNull()
    }

    @Test fun run() {
        val outPath = System.getProperty("aor.bench.out") ?: return
        classC(); classD(System.getProperty("aor.bench.in")); classE()
        File(outPath).writeText(cases.joinToString(",\n", "[\n", "\n]") { c ->
            fun j(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\t", " ") + "\""
            "{\"cls\":${j(c.cls)},\"name\":${j(c.name)},\"ok\":${c.ok},\"why\":${j(c.why)}" +
                (c.url?.let { ",\"url\":${j(it)},\"expect\":{${c.expect.entries.joinToString(",") { (k, v) -> "${j(k)}:${j(v)}" }}}" } ?: "") + "}"
        })
    }

    // ---------------- C: what a visitor can type, and the names it becomes ----------------
    private fun classC() {
        val tagRe = Regex("[A-Z]{1,3}|V\\d+")
        val blocked = listOf("ASS", "KKK", "NAZ", "FUK", "SEX")
        for ((label, raw) in listOf("empty" to "", "1 letter" to "Q", "2 letters" to "JO", "3 letters" to "LEO", "lower case" to "amy",
                "non-Latin (Cyrillic)" to "ЖУК", "non-Latin (Greek)" to "ΔΩΣ", "emoji" to "🔥🔥🔥", "spaces" to "A B", "digits" to "A1B",
                "4 letters" to "ABCD", "accented" to "ÉVA", "whitespace only" to "   ")) case("C", "initials $label ('$raw') -> a 1-3 letter tag or V<n>") {
            val t = Tags.clean(raw, 7)
            when { !tagRe.matches(t) -> "got '$t'"; raw.isBlank() && t != "V7" -> "blank gave '$t'"; else -> null }
        }
        for (b in blocked) case("C", "blocklisted initials $b (and lower case) -> V<n>") {
            listOf(Tags.clean(b, 4), Tags.clean(b.lowercase(), 4)).firstOrNull { it != "V4" }?.let { "got '$it'" }
        }
        case("C", "initials same as the champion get a suffix (KAI -> KAI2)") { Tags.unique("KAI", setOf("KAI")).takeIf { it != "KAI2" }?.let { "got $it" } }
        case("C", "same as 5 earlier players -> AMY, AMY2 .. AMY6") {
            val taken = mutableSetOf("KAI"); val got = (1..6).map { Tags.unique("AMY", taken).also { t -> taken += t } }
            got.takeIf { it != listOf("AMY", "AMY2", "AMY3", "AMY4", "AMY5", "AMY6") }?.toString()
        }
        case("C", "100 players with the same initials: no crash, all names distinct") {
            val taken = mutableSetOf<String>(); val got = (1..120).map { Tags.unique("AMY", taken).also { t -> taken += t } }
            if (got.toSet().size != got.size) "duplicates" else null
        }
        case("C", "V<n> from a time-out never collides with a typed tag") {
            val taken = mutableSetOf("V7"); Tags.unique(Tags.clean("", 7), taken).takeIf { it == "V7" }?.let { "V7 reused" }
        }
        case("C", "the visitor's tag is on every surface of the outcome (cards, QR, caption)") {
            val o = Outcome(5, "VISITOR 5", "B", "Shield when close.", "me.near ? 'shield' :", "lost", 90, 0, "KAI", 2, 16, "8.1", "me.near ? 'attack' :", "Attack.")
            o.tag = "AMY2"
            listOfNotNull(o.caption().takeIf { "AMY2" !in it }, o.pickCard().tag.takeIf { it != "AMY2" }, o.cardUrl().takeIf { "n=AMY2" !in it }, o.championCard().tail.takeIf { "AMY2" !in it }).firstOrNull()
        }
        case("C", "a new champion's tag holds the title, the rival the loss") {
            val o = Outcome(6, "VISITOR 6", "A", "Attack.", "me.near ? 'attack' :", "won", 0, 50, "KAI", 0, 0, "7.0"); o.tag = "LEO"
            if (o.holder != "LEO" || o.championCard().tag != "LEO" || o.headerSubs().second != "WINNER") "holder ${o.holder}" else null
        }
        case("C", "journal names: a suffixed tag (AMY2) round-trips through history.log") {
            val log = listOf("t visitor=1 pick=A winner=champion reason=ko", "t visitor=1 name=AMY tagged", "t visitor=2 pick=B winner=champion reason=ko", "t visitor=2 name=AMY2 tagged")
            Journal.ticker(log).takeIf { it != listOf("#2 AMY2 challenged", "#1 AMY challenged") }?.toString()
        }
    }

    // ---------------- D: the journal of a 100+ round run (written by bench.js in the plugin's format) ----------------
    private fun classD(dir: String?) {
        val hist = dir?.let { File(it, "D_history.log") }?.takeIf { it.exists() }
        val expect = dir?.let { File(it, "D_expect.json") }?.takeIf { it.exists() }?.readText()
        if (hist == null || expect == null) { cases += Case("D", "journal of the long run (needs the node half first)", false, "no D_history.log"); return }
        val lines = hist.readLines()
        val rounds = Regex("\"rounds\":(\\d+)").find(expect)!!.groupValues[1].toInt()
        val reign = Regex("\"reign\":(\\d+)").find(expect)!!.groupValues[1].toInt()
        case("D", "journal: rounds counted from history.log = rounds played ($rounds)") { Journal.rounds(lines).takeIf { it != rounds }?.let { "journal says $it" } }
        case("D", "journal: the reign after the run = the loop's own counter ($reign)") { Journal.reign(lines).takeIf { it != reign }?.let { "journal says $it" } }
        // replay: after every fight the journal (what a restarted IDE would read) agrees with the running counter, and the
        // outcome record's three reign numbers agree with each other (no "0 DEFENDED" next to "DEFENDS ×3")
        var run = 0; var bad = ""; var shown = 0
        val fights = lines.withIndex().filter { it.value.contains(" winner=") }
        for ((i, l) in fights) {
            val won = l.contains("winner=challenger")
            run = if (won) 0 else run + 1
            val prefix = lines.take(i + 1)
            if (Journal.reign(prefix) != run && bad.isEmpty()) bad = "after line ${i + 1}: journal ${Journal.reign(prefix)} vs loop $run"
            val kind = if (won) "won" else if (l.contains("reason=standoff")) "standoff" else "lost"
            val o = Outcome(i, "T", "A", "w", "x ? 'attack' :", kind, 1, 1, "R", run, Engine.tired(run), "1.0", "y ? 'shield' :", "s")
            val nums = listOf(o.championCard().outcome, o.headerSubs().first, o.readyLine()).mapNotNull { Regex("×(\\d+)").find(it)?.groupValues?.get(1)?.toInt() }
            if (nums.any { it != run } && bad.isEmpty()) bad = "visitor line ${i + 1}: card/header/ready say $nums, reign $run"
            if (!won && run > 0 && listOf(o.championCard().outcome, o.headerSubs().first, o.readyLine()).any { it.contains("0 DEFENDED") || it.contains("×0") } && bad.isEmpty()) bad = "×0 shown at reign $run"
            if (!won) shown++
        }
        case("D", "replay of ${fights.size} fights: journal reign = loop reign after every fight") { bad.takeIf { it.startsWith("after") } }
        case("D", "replay: card, header and ready line agree on DEFENDS ×N ($shown defences)") { bad.takeIf { !it.startsWith("after") && it.isNotEmpty() } }
        case("D", "journal: every visitor has a name for the ticker") {
            val names = Journal.names(lines); val missing = fights.map { Regex("visitor=(\\d+)").find(it.value)!!.groupValues[1] }.filter { it !in names }
            if (missing.isNotEmpty()) "no name for ${missing.take(5)}" else null
        }
        case("D", "ticker never shows null/undefined after the run") { Journal.ticker(lines, 50).firstOrNull { it.contains("null") || it.contains("undefined") } }
        case("D", "journal of a full day (6000 lines) reads in < 300 ms") {
            val big = (1..30).flatMap { lines }; val t0 = System.nanoTime()
            Journal.rounds(big); Journal.reign(big); Journal.names(big); Journal.ticker(big)
            val ms = (System.nanoTime() - t0) / 1_000_000; if (ms > 300) "$ms ms" else null
        }
    }

    // ---------------- E: the QR payload for every outcome, odd tags and Junie's sentences ----------------
    private fun classE() {
        val tags = listOf("AMY", "V7", "AMY99", "V123", "ZED2")
        val whys = listOf(
            "plain" to "Dodge when the champion is close and ready to strike.",
            "quotes" to "Shield when it says \"now\" and 'ready'.",
            "ampersand" to "Attack & dodge when hp < 50 && near = true; 100% sure #1 +2",
            "emoji" to "Dodge 🔥 when close, then strike 💥 hard",
            "300 chars" to ("Attack when the champion is close and its cooldown is over, " .repeat(5)).trim(),
            "one 300-char word" to "x".repeat(300),
            "empty" to "",
        )
        val codes = listOf(
            "short" to "    me.near ? 'attack' : // Attack up close.",
            "long with && and <" to "    me.near && enemy.cooldown < 1 && me.hp < enemy.hp && enemy.dodgeCooldown > 0 && me.cooldown < 1 && !enemy.guardBroken ? 'attack' : // x",
            "dense && < (head > 190 bytes)" to "    me.hp<1&&me.x<2&&me.x<3&&me.x<4&&me.x<5&&me.x<6&&me.x<7&&me.x<8&&me.x<9&&me.x<10 ? 'attack' : // x",
            "unicode" to "    me.near && enemy.hp < 50 ? 'shield' : // Шит",
        )
        var n = 0
        for (outcome in listOf("won", "lost", "standoff")) for ((wl, why) in whys) {
            val tag = tags[n % tags.size]; val (cl, code) = codes[n % codes.size]; val source = listOf("LIVE", "CACHED", "AUTO")[n % 3]; n++
            val name = "card $outcome · tag $tag · sentence $wl · code $cl · $source"
            val url = Qr.card(n, tag, if (n % 2 == 0) "A" else "B", why, code, outcome, 150 - n, n, "KAI", source)
            case("E", "$name: <= ${Qr.MAX_URL} bytes, QR version <= 8, decodes, fields intact") {
                val bytes = url.toByteArray().size
                val version = Encoder.encode(url, ErrorCorrectionLevel.L, mapOf(EncodeHintType.CHARACTER_SET to "UTF-8")).version.versionNumber
                val f = fragment(url)
                val wantCode = code.substringBefore("//").trim().replace(Regex("\\s+"), " ")
                when {
                    bytes > Qr.MAX_URL -> "$bytes bytes"
                    version > 8 -> "QR version $version"
                    decode(url) != url -> "QR does not decode back"
                    f["n"] != tag -> "tag decodes as '${f["n"]}'"
                    f["o"] != outcome -> "outcome '${f["o"]}'"
                    f["c"].isNullOrEmpty() || !wantCode.startsWith(Qr.unpack(f["c"]!!)) -> "code decodes as '${Qr.unpack(f["c"]!!)}'"
                    f["w"] != null && !why.trim().startsWith(f["w"]!!.removeSuffix("...").trimEnd()) -> "sentence decodes as '${f["w"]}'"
                    Regex("%[0-9A-Fa-f]?$").containsMatchIn(url.substringBefore("&w=")) -> "cut inside a %-escape"
                    else -> null
                }
            }
            val expect = mutableMapOf("tag" to tag)
            if (source == "AUTO") expect["absent"] = "Junie wrote it" else expect["text"] = "Junie wrote it"
            cases += Case("E", name, true, url = url, expect = expect)
        }
    }
}
