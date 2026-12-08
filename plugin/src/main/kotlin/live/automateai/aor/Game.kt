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
    private var round = history.takeIf { it.exists() }?.readLines()?.count { it.contains("winner=") } ?: 0
    private var reign = 0
    private var next: CompletableFuture<Offer?>? = null
    private var lastFight = "No fight yet: the bot walks forward and attacks when near."
    private var fighting = false
    private var lastResult: FightResult? = null
    private val nameFile = File(work, "champion_name")
    private var champName = nameFile.takeIf { it.exists() }?.readText()?.trim()?.ifBlank { null } ?: "CHAMPION"
    private val idle = javax.swing.Timer(30_000) { if (!fighting) arena.startAttract(lastResult, "YOUR TURN", "NO CODING · PRESS A OR B · BEAT THE CHAMPION") }.apply { isRepeats = false }
    val listeners = mutableListOf<() -> Unit>()

    val arena = ArenaPanel()
    private val status = JBLabel().apply { font = Booth.mono(Font.BOLD, 20f); foreground = Booth.TEXT }
    private val title = JBLabel().apply { font = Booth.mono(Font.BOLD, 22f); foreground = Booth.GOLD }
    private val recent = JBLabel().apply { font = Booth.mono(Font.BOLD, 20f); foreground = Booth.STAGE }
    private val liveChip = JBLabel(" LIVE ").apply { isOpaque = true; background = Booth.LIVE; foreground = Booth.STAGE; font = Booth.mono(Font.BOLD, 20f) }
    val nextButton = JButton("Next visitor").apply { isEnabled = false; addActionListener { playRound() } }
    private var editor: Editor? = null
    private var challEditor: Editor? = null
    private var champTrace: LineTrace? = null
    private var challTrace: LineTrace? = null
    private val challTitle = JBLabel("  CHALLENGER").apply { font = Booth.mono(Font.BOLD, 22f); foreground = Booth.CORAL }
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
        ed.colorsScheme.editorFontSize = 22
        editor = ed
        Disposer.register(this) { EditorFactory.getInstance().releaseEditor(ed) }
        // second real editor for the challenger's code, shown while it fights
        val challDoc = EditorFactory.getInstance().createDocument("")
        val ced = EditorFactory.getInstance().createEditor(challDoc, project, vf.fileType, true)
        ced.settings.apply { isLineNumbersShown = true; isFoldingOutlineShown = false; additionalLinesCount = 0; isUseSoftWraps = true }
        ced.colorsScheme.editorFontSize = 22
        challEditor = ced
        Disposer.register(this) { EditorFactory.getInstance().releaseEditor(ced) }
        foldHeader(ed)
        champTrace = LineTrace(ed, Booth.GOLD)
        challTrace = LineTrace(ced, Booth.CORAL)
        // layout (the art direction notes): fight band on top, the two real editors under it, a ticker at the bottom
        fun pane(head: JBLabel, comp: java.awt.Component) = JPanel(BorderLayout()).apply {
            background = Booth.ISLAND; border = javax.swing.BorderFactory.createMatteBorder(8, 8, 8, 8, Booth.STAGE)
            add(head.apply { border = javax.swing.BorderFactory.createEmptyBorder(8, 12, 8, 12) }, BorderLayout.NORTH); add(comp, BorderLayout.CENTER)
        }
        val editors = JBSplitter(false, 0.5f).apply { firstComponent = pane(title, ed.component); secondComponent = pane(challTitle, ced.component) }
        val ticker = JPanel(BorderLayout(16, 0)).apply {
            background = Color(0xFFD23D); border = javax.swing.BorderFactory.createEmptyBorder(10, 24, 10, 24)
            add(JPanel(java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 12, 0)).apply { isOpaque = false; add(liveChip); add(junieNote.apply { foreground = Booth.STAGE; font = Booth.mono(Font.BOLD, 20f) }) }, BorderLayout.WEST)
            add(recent, BorderLayout.CENTER)
            add(nextButton, BorderLayout.EAST)
        }
        root.background = Booth.STAGE
        root.add(JBSplitter(true, 0.46f).apply { firstComponent = arena; secondComponent = editors }, BorderLayout.CENTER)
        root.add(ticker, BorderLayout.SOUTH)
        // at the booth there is no button to find: A, B or Space starts the next round
        for (k in listOf(java.awt.event.KeyEvent.VK_A, java.awt.event.KeyEvent.VK_B, java.awt.event.KeyEvent.VK_SPACE))
            root.registerKeyboardAction({ if (nextButton.isEnabled) playRound() }, javax.swing.KeyStroke.getKeyStroke(k, 0), javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW)
        idle.start()
        showChampion(null)
        prepareNext()
        arena.setBanner("GET READY", "Junie is writing the first pair…", Booth.MUTED)
    }

    private fun showChampion(newLine: Int?) {
        title.text = "♛ $champName · bot.js · ${if (reign == 0) "new title" else "defended ×$reign"}"
        val names = history.takeIf { it.exists() }?.readLines().orEmpty().filter { it.contains(" crowned") }
            .associate { Regex("visitor=(\\d+)").find(it)?.groupValues?.get(1) to Regex("name=(\\S+)").find(it)?.groupValues?.get(1) }
        val lines = history.takeIf { it.exists() }?.readLines()?.filter { it.contains("winner=") }?.takeLast(5)?.reversed().orEmpty().map {
            val v = Regex("visitor=(\\d+)").find(it)?.groupValues?.get(1); val w = Regex("winner=(\\w+)").find(it)?.groupValues?.get(1)
            "#$v ${names[v]?.let { "$it " } ?: ""}${if (w == "challenger") "TOOK THE TITLE" else "lost"}"
        }
        recent.text = if (lines.isEmpty()) "NO CODING · PRESS A OR B · BEAT THE CHAMPION" else lines.joinToString("   ·   ")
        val ed = editor ?: return
        champTrace?.reset()
        ed.markupModel.removeAllHighlighters()
        if (newLine != null && newLine < ed.document.lineCount) {
            ed.markupModel.addLineHighlighter(newLine, HighlighterLayer.SELECTION - 1,
                TextAttributes().apply { backgroundColor = Color(0x3E2226) })
        }
    }

    private fun ui(r: () -> Unit) = ApplicationManager.getApplication().invokeLater(r)

    private var writing: javax.swing.Timer? = null   // live seconds while Junie works (review r1: status bar "… 11 s")
    private val junieNote = JBLabel().apply { font = font.deriveFont(Font.PLAIN, 13f); foreground = JBColor.GRAY }

    private fun prepareNext(championText: String = champion.readText(), defenses: Int = reign) {
        nextButton.isEnabled = false
        junieNote.text = "Junie is writing the next pair…"; liveChip.text = " JUNIE "
        val began = System.currentTimeMillis()
        writing?.stop()
        writing = javax.swing.Timer(1000) { junieNote.text = "Junie is writing the next pair… ${(System.currentTimeMillis() - began) / 1000} s" }.apply { start() }
        val out = File(work, "next")
        val champCopy = File(work, "champion_for_next.js").also { it.writeText(championText) }
        next = CompletableFuture.supplyAsync {
            runCatching { Engine.preparePair(home, champCopy, lastFight, out, defenses) }.onFailure { thisLogger().warn("AOR lane failed", it) }.getOrNull()
        }.whenComplete { offer, _ ->
            ui {
                writing?.stop()
                if (offer == null) { junieNote.text = "Junie had no pair this time. Press Next visitor to ask again.  "; nextButton.isEnabled = !fighting; next = null }
                else { liveChip.text = " ${offer.source} "; liveChip.background = if (offer.source == "LIVE") Booth.LIVE else Booth.DIM
                       junieNote.text = "Next pair ready · ${"%.0f".format(offer.secs)} s"
                       if (arena.bannerText == "GET READY") arena.setBanner("YOUR TURN", "NO CODING · PRESS A OR B · BEAT THE CHAMPION"); if (!fighting && !crowning) { status.text = "  Ready for the next visitor."; nextButton.isEnabled = true } }
                listeners.forEach { it() }
            }
        }
    }

    fun playRound() {
        val offer = next?.getNow(null)
        if (offer == null) { prepareNext(); return }
        nextButton.isEnabled = false
        idle.stop(); arena.stopAttract()
        val dlg = RoundDialog(project, root, offer, Engine.changedLine(champion, offer.a), Engine.changedLine(champion, offer.b), champion.readText())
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
        CompletableFuture.supplyAsync { Engine.fight(home, oldChampion, challenger, round, reign) }.whenComplete { r, err ->
            ui {
                if (r == null) { fighting = false; status.text = "  The arena failed: ${err?.message}"; nextButton.isEnabled = true; return@ui }
                lastFight = Engine.describe(r)
                history.appendText("${Instant.now()} visitor=$round pick=$letter timed_out=${dlg.timedOut} decide_ms=$decideMs source=${offer.source} matters=${offer.matters} " +
                    "winner=${r.winner} reason=${r.reason} hp=${r.champHp}/${r.challHp} ticks=${r.ticks.size}\n")
                val newChampion = if (r.challengerWon) challenger.readText() else oldChampion.readText()
                prepareNext(newChampion, if (r.challengerWon) 0 else reign + 1) // Junie starts on the next pair while this fight plays
                val chText = challenger.readText()
                WriteCommandAction.runWriteCommandAction(project) { challEditor?.document?.setText(chText) }
                challEditor?.let { foldHeader(it) }
                challTitle.text = "CHALLENGER · visitor $round · change $letter · ${offer.source}"
                champTrace?.reset(); challTrace?.reset(); champTrace?.arm(); challTrace?.arm()
                arena.play(r, champName, if (reign == 0) "NEW TITLE" else "DEFENDED ×$reign · TIRED −${Engine.tired(reign)} HP", "VISITOR $round", "\"$why\"",
                    onTick = { t -> champTrace?.fired(t.aLine); challTrace?.fired(t.bLine) }) {
                    fighting = false
                    lastResult = r
                    idle.restart()
                    if (r.challengerWon) reign = 0 else reign++
                    val winLine = (if (r.challengerWon) Engine.changedLine(oldChampion, challenger) else "").substringBefore("//").trim()
                    if (r.challengerWon) arena.setBanner("NEW CHAMPION", "visitor $round · \"$why\" · challenge their bot", Booth.CORAL, winLine)
                    else if (r.reason == "standoff") arena.setBanner("STANDOFF", "nobody landed a blow in 10 s · the title stays · YOUR TURN", Booth.MUTED)
                    else arena.setBanner("DEFENDED ×$reign", "the champion holds · YOUR TURN · PRESS A OR B", Booth.GOLD)
                    // the fight ends inside a Swing timer, which is not a write-safe context: write the new code through the IDE queue,
                    // then light up its line (07.12 runs 12–13: "Write-unsafe context" on New Champion)
                    if (r.challengerWon) writeChampion(newChampion) { showChampion(changed); crown(round, why, changed) } else showChampion(null)
                    if (!r.challengerWon && next?.isDone == true && next?.getNow(null) != null) { status.text = "  Ready for the next visitor."; nextButton.isEnabled = true }
                    else if (next == null) nextButton.isEnabled = true
                    listeners.forEach { it() }
                }
            }
        }
    }

    /** The winner types initials; the name goes on the title, into the ticker, and next to the winning line in the code. */
    private fun crown(visitor: Int, why: String, line: Int?) {
        crowning = true; nextButton.isEnabled = false
        val dlg = InitialsDialog(root, visitor, why)
        if (System.getProperty("aor.autoplay") != null) javax.swing.Timer(1500) { dlg.typeForTest(listOf("MAY", "ZED", "KAI", "ROX", "JUN").random()) }.apply { isRepeats = false }.start()
        dlg.show()
        champName = dlg.initials
        nameFile.writeText(champName)
        history.appendText("${Instant.now()} visitor=$visitor name=$champName crowned\n")
        val ed = editor
        if (ed != null && line != null && line < ed.document.lineCount) {
            ed.inlayModel.getAfterLineEndElementsInRange(0, ed.document.textLength).forEach { Disposer.dispose(it) }
            val stamp = java.time.LocalTime.now().withNano(0).withSecond(0)
            ed.inlayModel.addAfterLineEndElement(ed.document.getLineEndOffset(line), true, NameTag("← $champName · $stamp"))
        }
        showChampion(line)
        crowning = false
        if (next?.isDone == true && next?.getNow(null) != null) nextButton.isEnabled = true
    }
    private var crowning = false

    private class NameTag(val text: String) : com.intellij.openapi.editor.EditorCustomElementRenderer {
        override fun calcWidthInPixels(inlay: com.intellij.openapi.editor.Inlay<*>): Int =
            inlay.editor.contentComponent.getFontMetrics(Booth.mono(Font.BOLD, 18f)).stringWidth(text) + 24
        override fun paint(inlay: com.intellij.openapi.editor.Inlay<*>, g: java.awt.Graphics, r: java.awt.Rectangle, attrs: TextAttributes) {
            g.color = Booth.CORAL; g.fillRoundRect(r.x + 8, r.y + 2, r.width - 8, r.height - 4, 8, 8)
            g.color = Booth.STAGE; g.font = Booth.mono(Font.BOLD, 18f)
            g.drawString(text, r.x + 16, r.y + r.height - 6)
        }
    }

    /** Collapses the leading comment block into one "// …" line so the visitor sees the branches. */
    private fun foldHeader(ed: Editor) {
        val doc = ed.document
        var last = -1
        for (l in 0 until doc.lineCount) {
            val t = doc.getText(com.intellij.openapi.util.TextRange(doc.getLineStartOffset(l), doc.getLineEndOffset(l))).trim()
            if (t.startsWith("//")) last = l else break
        }
        if (last < 0) return
        ed.foldingModel.runBatchFoldingOperation {
            ed.foldingModel.allFoldRegions.forEach { ed.foldingModel.removeFoldRegion(it) }
            ed.foldingModel.addFoldRegion(0, doc.getLineEndOffset(last), "// bot header")?.isExpanded = false
        }
        fitFont(ed)
    }

    /** The champion's code grows by a line per title: shrink the font (22 → 13) until every visual row fits the editor. */
    private fun fitFont(ed: Editor, size: Int = 22) {
        ed.colorsScheme.editorFontSize = size
        ApplicationManager.getApplication().invokeLater {
            val rows = ed.offsetToVisualPosition(ed.document.textLength).line + 1
            val room = ed.scrollingModel.visibleArea.height
            if (room > 0 && rows * ed.lineHeight > room && size > 13) fitFont(ed, size - 1)
        }
    }

    private fun writeChampion(text: String, then: () -> Unit = {}) = ApplicationManager.getApplication().invokeLater {
        val vf = LocalFileSystem.getInstance().refreshAndFindFileByIoFile(champion) ?: return@invokeLater
        val doc = FileDocumentManager.getInstance().getDocument(vf) ?: return@invokeLater
        WriteCommandAction.runWriteCommandAction(project, "New Champion", null, {
            doc.setText(text)
            FileDocumentManager.getInstance().saveDocument(doc)
        })
        editor?.let { foldHeader(it) }
        then()
    }

    override fun dispose() {}

    companion object {
        const val STARTER = "// Arena bot. Called every tick, no memory between calls.\n" +
            "// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }\n" +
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
