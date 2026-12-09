package live.automateai.aor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class BoothGitTest {
    private fun git(dir: File, vararg a: String) = ProcessBuilder(listOf("git") + a).directory(dir).start().inputStream.readAllBytes().decodeToString().trim()

    @Test fun eachTitleIsACommitByTheFan() {
        val d = Files.createTempDirectory("booth").toFile().apply { deleteOnExit() }
        val bot = File(d, "bot.js").apply { writeText("starter\n") }
        bot.writeText("starter\nRAY line\n")
        assertTrue(BoothGit.commit(d, "bot.js", "RAY", "RAY took the title", starter = "starter\n"))
        bot.writeText("starter\nRAY line\nIVY line\n")
        assertTrue(BoothGit.commit(d, "bot.js", "IVY", "IVY took the title", starter = "starter\n"))
        assertEquals("IVY\nRAY\nKAI", git(d, "log", "--format=%an", "bot.js"))
        // blame: each line by its fan
        assertEquals(listOf("KAI", "RAY", "IVY"), git(d, "blame", "--line-porcelain", "bot.js").lines().filter { it.startsWith("author ") }.map { it.removePrefix("author ") })
    }

    /** ADV-WOW-5: the card names the title's commit; the hash is HEAD's, and the link stays within the QR budget. */
    @Test fun theCardCarriesTheTitlesCommit() {
        val d = Files.createTempDirectory("booth").toFile().apply { deleteOnExit() }
        val bot = File(d, "bot.js").apply { writeText("starter\n") }
        bot.writeText("starter\nRAY line\n")
        assertTrue(BoothGit.commit(d, "bot.js", "RAY", "RAY took the title", starter = "starter\n"))
        val h = BoothGit.head(d)
        assertEquals(git(d, "rev-parse", "--short=7", "HEAD"), h)
        val url = Qr.card(4, "RAY", "B", "Attack when near and the enemy just dodged, before it can shield again", "me.near && enemy.dodgeCooldown > 0 && me.cooldown < 1 ? 'attack' :",
            "won", 0, 88, "AMY", fired = 7, date = "261209", today = 4, titleToday = 3, lasted = "11.6", commit = h!!)
        assertTrue(url, url.contains("&h=$h"))
        assertTrue("${url.toByteArray().size} bytes: $url", url.toByteArray().size <= Qr.MAX_URL)
        assertEquals(null, BoothGit.head(Files.createTempDirectory("other").toFile()))   // not a booth folder: no hash
    }

    @Test fun someoneElsesRepositoryIsLeftAlone() {
        val d = Files.createTempDirectory("theirs").toFile().apply { deleteOnExit() }
        git(d, "init", "-q"); File(d, "bot.js").writeText("x\n")
        assertFalse(BoothGit.commit(d, "bot.js", "RAY", "m"))
        assertEquals("", git(d, "log", "--format=%an"))
    }
}
