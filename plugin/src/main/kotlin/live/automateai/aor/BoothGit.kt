package live.automateai.aor

import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The Living Champion's history as a real git log (review r8: "the lineage is a real edit history in the IDE"). Every new title
 * is a commit of bot.js with the fan's tag as the author, so IntelliJ's own Annotate and `git log bot.js` show who wrote what.
 *
 * Only in a booth folder this game set up: if the folder already is someone's repository, nothing is touched. So the booth
 * folder must come without a .git (tools/make_booth_project.sh; review r9: a pre-made .git kept every title out of git). No git on the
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

    /** The short hash of HEAD, or null (no git, not our folder, any failure). */
    fun head(dir: File): String? = if (!File(dir, MARK).exists()) null else runCatching {
        val p = ProcessBuilder("git", "rev-parse", "--short=7", "HEAD").directory(dir).redirectErrorStream(true).start()
        val out = p.inputStream.readAllBytes().toString(Charsets.UTF_8).trim()
        out.takeIf { p.waitFor(10, TimeUnit.SECONDS) && p.exitValue() == 0 && Regex("[0-9a-f]{7}").matches(it) }
    }.getOrNull()

    private fun ours(dir: File): Boolean {
        if (File(dir, MARK).exists()) return File(dir, ".git").isDirectory
        if (File(dir, ".git").exists()) return false
        // on main, as the booth toolbar showed it (review r4); an old git without -b falls back to its own default branch
        if (!run(dir, "init", "-q", "-b", "main") && !run(dir, "init", "-q")) return false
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

    fun refresh(project: com.intellij.openapi.project.Project, editor: com.intellij.openapi.editor.Editor, dir: File, file: File, attempt: Int = 0, onOn: (() -> Unit)? = null) {
        if (!File(dir, ".aor/git_ours").exists()) return   // only a history this booth wrote
        com.intellij.openapi.application.ApplicationManager.getApplication().executeOnPooledThread {
            if (attempt > 0) Thread.sleep(800L * attempt)
            runCatching {
                val mgr = com.intellij.openapi.vcs.ProjectLevelVcsManager.getInstance(project)
                if (mgr.directoryMappings.none { File(it.directory).canonicalPath == dir.canonicalPath && it.vcs == "Git" }) {
                    mgr.directoryMappings = listOf(com.intellij.openapi.vcs.VcsDirectoryMapping(dir.canonicalPath, "Git"))
                }
                val vf = com.intellij.openapi.vfs.LocalFileSystem.getInstance().refreshAndFindFileByIoFile(file) ?: return@runCatching
                vf.refresh(false, false)
                // the commit came from the git CLI: let IntelliJ see the new .git/HEAD and refs, so its Git repository (and the
                // annotation cache keyed by the file's current revision) moves to the new commit (09.12 ide25: 10 lines for 11, 4 times)
                com.intellij.openapi.vfs.LocalFileSystem.getInstance().refreshAndFindFileByIoFile(File(dir, ".git"))?.refresh(false, true)
                com.intellij.openapi.vcs.changes.VcsDirtyScopeManager.getInstance(project).fileDirty(vf)
                val vcs = mgr.getVcsFor(vf) ?: run { log.info("AOR annotate: no VCS for $file yet"); return@runCatching }
                for (c in listOf(com.intellij.openapi.vcs.VcsConfiguration.StandardConfirmation.ADD, com.intellij.openapi.vcs.VcsConfiguration.StandardConfirmation.REMOVE))
                    mgr.getStandardConfirmation(c, vcs).value = com.intellij.openapi.vcs.VcsShowConfirmationOption.Value.DO_NOTHING_SILENTLY
                // git4idea's annotate runs a cancellable coroutine: it needs a progress indicator on this thread (09.12 ide23: SEVERE "no ProgressIndicator")
                val annotation = com.intellij.openapi.progress.ProgressManager.getInstance().runProcess(
                    com.intellij.openapi.util.Computable { vcs.annotationProvider?.annotate(vf) }, com.intellij.openapi.progress.EmptyProgressIndicator()) ?: return@runCatching
                // 09.12 ide24: on the second title git annotated the file before VFS saw the new bot.js (10 lines for 11), and the IDE
                // dropped the stale column at once. Annotate again until the line counts agree.
                val lines = com.intellij.openapi.application.ReadAction.compute<Int, RuntimeException> { editor.document.lineCount.let { n -> if (editor.document.text.endsWith("\n")) n - 1 else n } }
                // r10 K5: a title that replaces a line keeps the line count, so a count check passed an annotation of the previous
                // commit and the IDE closed it a second later (fix_run4: gutter on at +0.4 s, gone at +2.4 s). Check the revision too.
                val head = BoothGit.head(dir)
                val rev = annotation.currentRevision?.asString()
                val stale = head != null && rev != null && !rev.startsWith(head) && !head.startsWith(rev)
                if ((annotation.lineCount != lines || stale) && attempt < 4) {
                    log.warn("AOR annotate: ${annotation.lineCount} lines for $lines, rev $rev head $head, again"); annotation.dispose(); refresh(project, editor, dir, file, attempt + 1, onOn); return@runCatching
                }
                com.intellij.openapi.application.ApplicationManager.getApplication().invokeLater {
                    if (!editor.isDisposed) {
                        // the gutter shows the fan, not "Today": a column of "Today KAI / Today ZOE" made the name a third of each label (film review r6 WOW §6.3)
                        com.intellij.vcsUtil.VcsUtil.setAspectAvailability(com.intellij.openapi.vcs.annotate.LineAnnotationAspect.DATE, false)
                        com.intellij.openapi.vcs.actions.AnnotateToggleAction.doAnnotate(editor, project, annotation, vcs); log.warn("AOR annotate: on ${file.name}, ${annotation.lineCount} lines")
                        onOn?.invoke()
                    }
                }
            }.onFailure { log.warn("AOR annotate failed (booth goes on without it)", it) }
        }
    }
}
