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
        // r10c K6: a loss whose winning read has two conditions keeps it (4 characters), still within the QR budget
        val lost = Qr.card(5, "DOT", "A", "Dodge when hurt and the enemy can hit", "me.near && me.hp < 40 && enemy.cooldown < 1 ? 'dodge' :",
            "lost", 88, 0, "MAY", fired = 7, date = "261219", today = 5, lasted = "11.6", read = "sd", lesson = "dhk4")
        assertTrue(lost, lost.contains("&e=dhk4"))
        assertTrue("${lost.toByteArray().size} bytes: $lost", lost.toByteArray().size <= Qr.MAX_URL)
        assertEquals(null, BoothGit.head(Files.createTempDirectory("other").toFile()))   // not a booth folder: no hash
    }

    @Test fun someoneElsesRepositoryIsLeftAlone() {
        val d = Files.createTempDirectory("theirs").toFile().apply { deleteOnExit() }
        git(d, "init", "-q"); File(d, "bot.js").writeText("x\n")
        assertFalse(BoothGit.commit(d, "bot.js", "RAY", "m"))
        assertEquals("", git(d, "log", "--format=%an"))
    }

    /** review r9: tools/make_booth_project.sh made a .git first, BoothGit took it for someone else's repository and no title was
     *  committed (booth git log = the script's commit only). The script's folder must let the first title commit, on main. */
    @Test fun theBoothScriptsFolderGetsTheTitles() {
        val parent = Files.createTempDirectory("boothparent").toFile().apply { deleteOnExit() }
        val p = ProcessBuilder("sh", File("../tools/make_booth_project.sh").absolutePath, parent.absolutePath).redirectErrorStream(true).start()
        val out = p.inputStream.readAllBytes().decodeToString(); assertEquals(out, 0, p.waitFor())
        val d = File(parent, "accept-or-reject")
        assertFalse("the script made a .git", File(d, ".git").exists())
        File(d, "bot.js").writeText("starter\nLEO line\n")
        assertTrue(BoothGit.commit(d, "bot.js", "LEO", "LEO took the title", starter = "starter\n"))
        assertEquals("LEO\nKAI", git(d, "log", "--format=%an", "bot.js"))
        assertEquals("main", git(d, "rev-parse", "--abbrev-ref", "HEAD"))
    }
}
