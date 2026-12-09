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

/**
 * IntelliJ's own Annotate gutter on the champion's bot.js, from the booth's git history (review r8 ADV-TWIN-1 / ADV-13-5:
 * "the commits exist; the screen does not show IntelliJ's Annotate"). The booth folder is mapped to Git once, with silent
 * add/remove confirmations so no VCS dialog ever opens at the booth; any failure leaves the editor as it was.
 */
object BoothAnnotate {
    private val log = com.intellij.openapi.diagnostic.Logger.getInstance(BoothAnnotate::class.java)

    fun refresh(project: com.intellij.openapi.project.Project, editor: com.intellij.openapi.editor.Editor, dir: File, file: File) {
        if (!File(dir, ".aor/git_ours").exists()) return   // only a history this booth wrote
        com.intellij.openapi.application.ApplicationManager.getApplication().executeOnPooledThread {
            runCatching {
                val mgr = com.intellij.openapi.vcs.ProjectLevelVcsManager.getInstance(project)
                if (mgr.directoryMappings.none { File(it.directory).canonicalPath == dir.canonicalPath && it.vcs == "Git" }) {
                    mgr.directoryMappings = listOf(com.intellij.openapi.vcs.VcsDirectoryMapping(dir.canonicalPath, "Git"))
                }
                val vf = com.intellij.openapi.vfs.LocalFileSystem.getInstance().refreshAndFindFileByIoFile(file) ?: return@runCatching
                vf.refresh(false, false)
                val vcs = mgr.getVcsFor(vf) ?: run { log.info("AOR annotate: no VCS for $file yet"); return@runCatching }
                for (c in listOf(com.intellij.openapi.vcs.VcsConfiguration.StandardConfirmation.ADD, com.intellij.openapi.vcs.VcsConfiguration.StandardConfirmation.REMOVE))
                    mgr.getStandardConfirmation(c, vcs).value = com.intellij.openapi.vcs.VcsShowConfirmationOption.Value.DO_NOTHING_SILENTLY
                val annotation = vcs.annotationProvider?.annotate(vf) ?: return@runCatching
                com.intellij.openapi.application.ApplicationManager.getApplication().invokeLater {
                    if (!editor.isDisposed) com.intellij.openapi.vcs.actions.AnnotateToggleAction.doAnnotate(editor, project, annotation, vcs)
                }
            }.onFailure { log.warn("AOR annotate failed (booth goes on without it)", it) }
        }
    }
}
