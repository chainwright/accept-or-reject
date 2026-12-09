package live.automateai.aor

import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The Living Champion's history as a real git log (review r8: "the lineage is a real edit history in the IDE"). Every new title
 * is a commit of bot.js with the fan's tag as the author, so IntelliJ's own Annotate and `git log bot.js` show who wrote what.
 *
 * Only in a booth folder this game set up: if the folder already is someone's repository, nothing is touched. No git on the
 * PATH, a failing command, a slow disk: the game goes on without history (every call returns false, never throws).
 */
object BoothGit {
    private const val MARK = ".aor/git_ours"

    private fun run(dir: File, vararg args: String): Boolean = runCatching {
        val p = ProcessBuilder(listOf("git", "-c", "user.name=Accept or Reject booth", "-c", "user.email=booth@localhost", "-c", "commit.gpgsign=false") + args)
            .directory(dir).redirectErrorStream(true).start()
        p.inputStream.readAllBytes()
        p.waitFor(10, TimeUnit.SECONDS) && p.exitValue() == 0
    }.getOrDefault(false)

    private fun ours(dir: File): Boolean {
        if (File(dir, MARK).exists()) return File(dir, ".git").isDirectory
        if (File(dir, ".git").exists()) return false
        if (!run(dir, "init", "-q")) return false
        File(dir, MARK).apply { parentFile.mkdirs(); writeText("this booth folder's git history is the champion's lineage\n") }
        File(dir, ".gitignore").takeIf { !it.exists() }?.writeText(".aor/\nvisitors/\n.idea/\n")
        return true
    }

    /** Commits [file] (relative to [dir]) as [tag]. The first call also commits the starter as KAI, so the log starts at the root. */
    fun commit(dir: File, file: String, tag: String, message: String, starter: String? = null): Boolean {
        if (!ours(dir)) return false
        if (!run(dir, "rev-parse", "-q", "--verify", "HEAD") && starter != null) {
            val f = File(dir, file); val now = f.readText()
            f.writeText(starter)
            run(dir, "add", file, ".gitignore"); run(dir, "commit", "-q", "--author", "KAI <kai@booth.local>", "-m", "KAI: the starter bot")
            f.writeText(now)
        }
        if (!run(dir, "add", file)) return false
        val who = tag.filter { it.isLetterOrDigit() }.ifEmpty { "FAN" }
        return run(dir, "commit", "-q", "--author", "$who <${who.lowercase()}@booth.local>", "-m", message)
    }
}
