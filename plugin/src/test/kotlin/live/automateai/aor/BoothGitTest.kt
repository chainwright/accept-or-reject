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

    @Test fun someoneElsesRepositoryIsLeftAlone() {
        val d = Files.createTempDirectory("theirs").toFile().apply { deleteOnExit() }
        git(d, "init", "-q"); File(d, "bot.js").writeText("x\n")
        assertFalse(BoothGit.commit(d, "bot.js", "RAY", "m"))
        assertEquals("", git(d, "log", "--format=%an"))
    }
}
