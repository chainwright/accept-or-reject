package live.automateai.aor

import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.diagnostic.thisLogger
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.editor.markup.HighlighterLayer
import com.intellij.openapi.editor.markup.HighlighterTargetArea
import com.intellij.openapi.editor.markup.TextAttributes
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.JBColor
import com.intellij.ui.JBSplitter
import com.intellij.ui.components.JBLabel
import com.intellij.ui.content.ContentFactory
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Font
import java.io.File
import java.time.Instant
import java.util.concurrent.CompletableFuture
import javax.swing.JButton
import javax.swing.JPanel

/**
 * King of the hill. The champion is <project>/bot.js. Each visitor:
 *   1. sees Junie's two one-line changes to the champion in the diff viewer and accepts one (10 s);
 *   2. watches that challenger fight the champion (up to 20 s);
 *   3. if the challenger wins, it becomes the new champion: bot.js is rewritten and the new line lights up in the editor.
 * While a fight plays, Junie is already writing the pair for the next visitor against the new champion.
 */
class Game(private val project: Project) : Disposable {
    private val dir = File(project.basePath!!)
    private val home = Engine.home(dir)
    private val champion = File(dir, "bot.js")
    private val work = File(dir, ".aor").apply { mkdirs() }
    private val history = File(work, "history.log")
    private var round = history.takeIf { it.exists() }?.readLines()?.count { it.isNotBlank() } ?: 0
    private var reign = 0
    private var next: CompletableFuture<Offer?>? = null
    private var lastFight = "No fight yet: the bot walks forward and attacks when near."
    private var fighting = false
    val listeners = mutableListOf<() -> Unit>()

    val arena = ArenaPanel()
    private val status = JBLabel().apply { font = font.deriveFont(Font.BOLD, 16f) }
    private val title = JBLabel().apply { font = font.deriveFont(Font.BOLD, 18f) }
    private val recent = JBLabel().apply { font = font.deriveFont(Font.PLAIN, 13f); foreground = JBColor.GRAY }
    val nextButton = JButton("Next visitor").apply { isEnabled = false; addActionListener { playRound() } }
    private var editor: Editor? = null
    private var challEditor: Editor? = null
    private var champTrace: LineTrace? = null
    private var challTrace: LineTrace? = null
    private val challTitle = JBLabel("  Challenger").apply { font = font.deriveFont(Font.BOLD, 18f) }
    val root = JPanel(BorderLayout())

    /** Called once on the UI thread when the game is first shown. */
    fun start() {
        if (editor != null) return
        if (!champion.exists()) champion.writeText(STARTER)
        val vf = LocalFileSystem.getInstance().refreshAndFindFileByIoFile(champion)!!
        val doc = FileDocumentManager.getInstance().getDocument(vf)!!
        // the real IDE editor, read-only, so the champion's code looks exactly like code in the IDE
        val ed = EditorFactory.getInstance().createEditor(doc, project, vf, true)
        ed.settings.apply { isLineNumbersShown = true; isFoldingOutlineShown = false; additionalLinesCount = 0; isUseSoftWraps = true }
        ed.colorsScheme.editorFontSize = 17
        editor = ed
        Disposer.register(this) { EditorFactory.getInstance().releaseEditor(ed) }
        // second real editor for the challenger's code, shown while it fights
        val challDoc = EditorFactory.getInstance().createDocument("")
        val ced = EditorFactory.getInstance().createEditor(challDoc, project, vf.fileType, true)
        ced.settings.apply { isLineNumbersShown = true; isFoldingOutlineShown = false; additionalLinesCount = 0; isUseSoftWraps = true }
        challEditor = ced
        Disposer.register(this) { EditorFactory.getInstance().releaseEditor(ced) }
        champTrace = LineTrace(ed, Color(0xF5C451))
        challTrace = LineTrace(ced, Color(0xF07A4F))
        val champPane = JPanel(BorderLayout()).apply { add(title, BorderLayout.NORTH); add(ed.component, BorderLayout.CENTER) }
        val challPane = JPanel(BorderLayout()).apply { add(challTitle, BorderLayout.NORTH); add(ced.component, BorderLayout.CENTER) }
        val left = JBSplitter(true, 0.5f).apply { firstComponent = champPane; secondComponent = challPane }
        val right = JPanel(BorderLayout()).apply {
            add(JPanel(BorderLayout()).apply { add(status, BorderLayout.CENTER); add(JPanel(BorderLayout()).apply { add(junieNote, BorderLayout.CENTER); add(nextButton, BorderLayout.EAST) }, BorderLayout.EAST) }, BorderLayout.NORTH)
            add(arena, BorderLayout.CENTER)
            add(recent, BorderLayout.SOUTH)
        }
        root.add(JBSplitter(false, 0.42f).apply { firstComponent = left; secondComponent = right }, BorderLayout.CENTER)
        showChampion(null)
        prepareNext()
    }

    private fun showChampion(newLine: Int?) {
        title.text = "  Champion bot · $round visitors so far · held the title $reign fight${if (reign == 1) "" else "s"}"
        val lines = history.takeIf { it.exists() }?.readLines()?.takeLast(5)?.reversed().orEmpty().map {
            val v = Regex("visitor=(\\d+)").find(it)?.groupValues?.get(1); val w = Regex("winner=(\\w+)").find(it)?.groupValues?.get(1)
            "#$v ${if (w == "challenger") "took the title" else "lost"}"
        }
        recent.text = if (lines.isEmpty()) " " else "  Last visitors: " + lines.joinToString("  ·  ")
        val ed = editor ?: return
        champTrace?.reset()
        ed.markupModel.removeAllHighlighters()
        if (newLine != null && newLine < ed.document.lineCount) {
            ed.markupModel.addLineHighlighter(newLine, HighlighterLayer.SELECTION - 1,
                TextAttributes().apply { backgroundColor = JBColor(Color(0xFFF3B0), Color(0x4A4420)) })
        }
    }

    private fun ui(r: () -> Unit) = ApplicationManager.getApplication().invokeLater(r)

    private val junieNote = JBLabel().apply { font = font.deriveFont(Font.PLAIN, 13f); foreground = JBColor.GRAY }

    private fun prepareNext(championText: String = champion.readText()) {
        nextButton.isEnabled = false
        junieNote.text = "Junie is writing two changes for the next visitor…  "
        val out = File(work, "next")
        val champCopy = File(work, "champion_for_next.js").also { it.writeText(championText) }
        next = CompletableFuture.supplyAsync {
            runCatching { Engine.preparePair(home, champCopy, lastFight, out) }.onFailure { thisLogger().warn("AOR lane failed", it) }.getOrNull()
        }.whenComplete { offer, _ ->
            ui {
                if (offer == null) { junieNote.text = "Junie had no pair this time. Press Next visitor to ask again.  "; nextButton.isEnabled = !fighting; next = null }
                else { junieNote.text = "Junie's next pair is ready (${offer.source}).  "; if (!fighting) { status.text = "  Ready for the next visitor."; nextButton.isEnabled = true } }
                listeners.forEach { it() }
            }
        }
    }

    fun playRound() {
        val offer = next?.getNow(null)
        if (offer == null) { prepareNext(); return }
        nextButton.isEnabled = false
        val dlg = RoundDialog(project, root, offer, Engine.changedLine(champion, offer.a), Engine.changedLine(champion, offer.b))
        val shown = System.currentTimeMillis()
        dlg.show()
        val decideMs = System.currentTimeMillis() - shown
        val picked = if (dlg.choice == 2) offer.b else offer.a
        val letter = if (dlg.choice == 2) "B" else "A"
        val why = if (dlg.choice == 2) offer.whyB else offer.whyA
        round++
        // keep the challenger: the offer folder is overwritten by the next preparation
        val challenger = File(work, "challenger.js").also { picked.copyTo(it, overwrite = true) }
        val oldChampion = File(work, "champion_in_fight.js").also { champion.copyTo(it, overwrite = true) }
        val changed = oldChampion.readLines().let { old -> challenger.readLines().indices.firstOrNull { challenger.readLines()[it] != old.getOrNull(it) } }
        fighting = true
        status.text = "  Visitor $round: \"$why\"${if (dlg.timedOut) " (time ran out, picked at random)" else ""}"
        CompletableFuture.supplyAsync { Engine.fight(home, oldChampion, challenger, round) }.whenComplete { r, err ->
            ui {
                if (r == null) { fighting = false; status.text = "  The arena failed: ${err?.message}"; nextButton.isEnabled = true; return@ui }
                lastFight = Engine.describe(r)
                history.appendText("${Instant.now()} visitor=$round pick=$letter timed_out=${dlg.timedOut} decide_ms=$decideMs source=${offer.source} matters=${offer.matters} " +
                    "winner=${r.winner} reason=${r.reason} hp=${r.champHp}/${r.challHp} ticks=${r.ticks.size}\n")
                val newChampion = if (r.challengerWon) challenger.readText() else oldChampion.readText()
                prepareNext(newChampion) // Junie starts on the next pair while this fight plays
                val chText = challenger.readText()
                WriteCommandAction.runWriteCommandAction(project) { challEditor?.document?.setText(chText) }
                challTitle.text = "  Visitor $round · change $letter · \"$why\""
                champTrace?.reset(); challTrace?.reset()
                arena.play(r, "CHAMPION", "VISITOR $round (change $letter)", onTick = { t -> champTrace?.fired(t.aLine); challTrace?.fired(t.bLine) }) {
                    fighting = false
                    if (r.challengerWon) { writeChampion(newChampion); reign = 0 } else reign++
                    arena.setBanner(if (r.challengerWon) "NEW CHAMPION: visitor $round" else "TITLE DEFENDED")
                    showChampion(if (r.challengerWon) changed else null)
                    if (next?.isDone == true && next?.getNow(null) != null) { status.text = "  Ready for the next visitor."; nextButton.isEnabled = true }
                    else if (next == null) nextButton.isEnabled = true
                    listeners.forEach { it() }
                }
            }
        }
    }

    private fun writeChampion(text: String) {
        val vf = LocalFileSystem.getInstance().refreshAndFindFileByIoFile(champion) ?: return
        val doc = FileDocumentManager.getInstance().getDocument(vf) ?: return
        WriteCommandAction.runWriteCommandAction(project, "New Champion", null, {
            doc.setText(text)
            FileDocumentManager.getInstance().saveDocument(doc)
        })
    }

    override fun dispose() {}

    companion object {
        const val STARTER = "// Arena bot. Called every tick, no memory between calls.\n" +
            "// me / enemy: { hp, x, near, cooldown, dodgeCooldown, distance }\n" +
            "function move(me, enemy) {\n  return (\n    me.near ? 'attack' :\n    'forward'\n  );\n}\nmodule.exports = { move };\n"
        private val games = HashMap<Project, Game>()
        fun of(project: Project) = games.getOrPut(project) { Game(project).also { Disposer.register(project, it) } }
    }
}

class GameToolWindowFactory : ToolWindowFactory {
    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val game = Game.of(project)
        toolWindow.contentManager.addContent(ContentFactory.getInstance().createContent(game.root, null, false))
        game.start()
    }
}
