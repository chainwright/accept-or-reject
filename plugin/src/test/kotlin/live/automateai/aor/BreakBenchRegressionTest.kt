package live.automateai.aor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Defects the break-it bench found (bench/RESULTS.md, 08.12). Each test failed on the code before its fix. */
class BreakBenchRegressionTest {
    /** URLSearchParams-style decode of the card fragment: '+' is a space, a broken %-escape stays literal (as on the phone). */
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

    @Test fun uniqueNeverThrowsWhenEverySuffixIsTaken() {
        val taken = (listOf("AMY") + (2..99).map { "AMY$it" }).toSet()
        val t = Tags.unique("AMY", taken)
        assertFalse(t in taken)
    }

    @Test fun cleanKeepsOnlyThreeLatinLetters() {
        for (raw in listOf("A B", "ЖЖЖ", "🔥🔥", "ab1", "ABCD", " e ")) {
            val t = Tags.clean(raw, 5)
            assertTrue("'$raw' -> '$t'", Regex("[A-Z]{1,3}|V\\d+").matches(t))
        }
        assertEquals("V5", Tags.clean("kkk", 5))
    }

    @Test fun emojiInJuniesSentenceSurvivesTheLink() {
        val why = "Dodge 🔥 when the champion is close"
        val url = Qr.card(3, "AMY", "A", why, "me.near ? 'dodge' :", "won", 0, 40, "KAI")
        val w = fragment(url)["w"].orEmpty()
        assertTrue("w='$w' from $url", w.isNotEmpty() && why.startsWith(w))
    }

    @Test fun longCodeIsCutBetweenEscapesAndStillFits() {
        // dense code: every & and < costs 3 bytes in the link, so the head alone passes 190 bytes and gets cut
        val line = "    me.hp<1&&me.x<2&&me.x<3&&me.x<4&&me.x<5&&me.x<6&&me.x<7&&me.x<8&&me.x<9&&me.x<10 ? 'attack' : // x"
        val url = Qr.card(123, "AMY99", "B", "Attack when it is ready.", line, "standoff", 150, 150, "ZED42")
        assertTrue("${url.toByteArray().size} bytes", url.toByteArray().size <= Qr.MAX_URL)
        assertFalse("cut inside an escape: $url", Regex("%[0-9A-Fa-f]?$").containsMatchIn(url.substringAfter("&c=").substringBefore("&w=")))
        val c = fragment(url)["c"].orEmpty()
        val code = line.substringBefore("//").trim().replace(Regex("\\s+"), " ")
        assertTrue("c='$c'", c.isNotEmpty() && code.startsWith(Qr.unpack(c)))   // r10 K6: the line travels packed
    }

    private fun fakeHome(script: String): File = Files.createTempDirectory("aor-engine-").toFile().apply {
        File(this, "arena.js").writeText(script); File(this, "lane.js").writeText(script)
    }

    /** The arena prints its result and then never exits (a promise job, a helper process): the booth must not wait forever. */
    @Test(timeout = 60_000) fun fightReturnsWhenTheArenaHangsAfterItsResult() {
        val home = fakeHome("console.log('RESULT champion ko 150 0 1'); console.log('T 0.00 150 attack 10.00 0 idle - - -'); setInterval(() => {}, 1e9);\n")
        val f = File(home, "x.js").apply { writeText("") }
        val t0 = System.currentTimeMillis()
        val r = runCatching { Engine.fight(home, f, f, 1, 0) }
        assertTrue("took ${System.currentTimeMillis() - t0} ms", System.currentTimeMillis() - t0 < 45_000)
        r.getOrNull()?.let { assertEquals("champion", it.winner) }
    }

    /** A lane that dies before writing pair.json must not hand the booth the previous visitor's pair again. */
    @Test fun preparePairDoesNotReuseAStalePair() {
        val home = fakeHome("process.exit(1);\n")
        val out = File(home, "next").apply { mkdirs() }
        File(out, "pair.json").writeText("{\n \"source\": \"LIVE\",\n \"secs\": 9,\n \"matters\": true\n}")
        File(out, "A.js").writeText("old"); File(out, "B.js").writeText("old")
        val f = File(home, "c.js").apply { writeText("") }
        assertNull(Engine.preparePair(home, f, "last", out, 0))
    }
}
