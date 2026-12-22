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
    private var outcome: Outcome? = null   // the last fight's outcome record: the result screen and the next ready screen read only this
    private val journal get() = history.takeIf { it.exists() }?.readLines().orEmpty()
    private var round = Journal.rounds(journal)
    private var reign = Journal.reign(journal)   // survives an IDE restart: the champion stays as tired as it was
    private var next: CompletableFuture<Offer?>? = null
    private var lastFight = "No fight yet: the bot walks forward and attacks when near."
    private var fighting = false
    private val nameFile = File(work, "champion_name")
    /** who wrote each line of the champion, and the graveyard (review r8 direction 1, the Living Champion) */
    private val lineage = Lineage(File(work, "lineage.tsv"))
    private val beams by lazy { Beams(arena) }
    private fun beam(side: Int): (Editor, Int) -> Unit = { e, l -> beams.fire(e, l, side, if (side == 0) Booth.GOLD else Booth.CORAL) }
    /** the graveyard strip under the champion's code: lines that were knocked out, newest first, with how long they lived */
    private val grave = JBLabel().apply { font = Booth.mono(Font.BOLD, 18f); foreground = Booth.MUTED; isVisible = false }
    /** the champion's code before and after a new title, until the winner types their tag */
    private var pendingCrown: Pair<String, String>? = null
    private var champName = nameFile.takeIf { it.exists() }?.readText()?.trim()?.ifBlank { null } ?: "KAI"   // a name from the first visitor on (review r3: "Beat CHAMPION." read as a placeholder)
    /** 30 s after a fight: make sure the ready screen is up with words that match the pair. It used to start an attract loop
     *  (the last fight dimmed under the title) with a copy of the sub-line taken then; a pair that came in later never reached
     *  it (review r9 05_ready: "NO CODING · PICK ONE" under a ready LIVE pair), and it was a third ready layout (ADV-03-7). */
    private val idle = javax.swing.Timer(30_000) { if (!busy()) { headerBetweenFights(); ReadyCopy.refresh(arena, beatLine(), next?.getNow(null)?.source) } }.apply { isRepeats = false }
    /** a choice, a fight, the result or its replay is on screen: the ready screen's words wait */
    private fun busy() = fighting || choosing != null || crowning || arena.replaying || arena.cardOnResult
    /** Fan loop (review r2): the ready screen names the champion to beat; a fresh title is "BEAT KAI", not "YOUR TURN". */
    private fun beatLine() = "BEAT $champName"
    private fun readySub(source: String? = next?.getNow(null)?.source) = ReadyCopy.sub(source)
    private fun reignLine() = if (reign == 0 && journal.none { it.contains("crowned") }) "STARTER BOT · 0 DEFENDED" else if (reign == 0) "NEW TITLE" else "DEFENDED ×$reign · TIRED −${Engine.tired(reign)} HP"
    /** The result stays on screen at least 6 s, so the crowd sees who won before the next visitor can start (review r2 fan loop). */
    private var resultUntil = 0L
    val readyForNext get() = nextButton.isEnabled && System.currentTimeMillis() >= resultUntil && !arena.cardOnResult && !wallOn
    private fun headerBetweenFights() = arena.setHeader(outcome?.holder ?: champName, outcome?.readyLine() ?: reignLine(), "NEXT: YOU", "", 150 - Engine.tired(reign))   // the big A/B keys under it say it (review r4: 20-px line too small for 2 m)
    val listeners = mutableListOf<() -> Unit>()

    val arena = ArenaPanel()
    private var vsplit: JBSplitter? = null
    private val baseSplit = if (System.getProperty("aor.frame") == "ide") 0.54f else 0.46f
    private val title = JBLabel().apply { font = Booth.mono(Font.BOLD, 22f); foreground = Booth.GOLD
        addComponentListener(object : java.awt.event.ComponentAdapter() { override fun componentResized(e: java.awt.event.ComponentEvent) = fitTitle() }) }
    /** the champion's name plate, longest first; the longest that fits the pane is shown, never a label cut with "…" */
    private var titleVariants = listOf<String>()
    private fun fitTitle() {
        if (titleVariants.isEmpty()) return
        val room = title.width - title.insets.left - title.insets.right
        title.text = if (room <= 0) titleVariants.first() else ChampTitle.pick(titleVariants, room) { title.getFontMetrics(title.font).stringWidth(it) }
    }
    private val recent = JBLabel().apply { font = Booth.mono(Font.BOLD, 20f); foreground = Booth.STAGE }
    private val liveChip = JBLabel(" LIVE ").apply { isOpaque = true; background = Booth.LIVE; foreground = Booth.STAGE; font = Booth.mono(Font.BOLD, 20f) }
    val nextButton = JButton("Next visitor").apply { isEnabled = false; addActionListener { playRound() } }
    private var editor: Editor? = null
    private var challEditor: Editor? = null          // in-memory: Junie's two hunks during the choice
    private var visitorEditor: Editor? = null        // a real file editor on visitors/visitor-N.js during the fight
    private var sessionEditor: Editor? = null        // Junie's session for the next visitor, on the ready screen (JunieSession)
    private var sessionOn = false
    private var writingSince = 0L
    private val challHost = JPanel(BorderLayout())
    private var champTrace: LineTrace? = null
    private var challTrace: LineTrace? = null
    private val challTitle = JBLabel("  CHALLENGER").apply { font = Booth.mono(Font.BOLD, 22f); foreground = Booth.CORAL }
    val root = JPanel(BorderLayout())
    val ticker = JPanel(BorderLayout(16, 0))

    /** Called once on the UI thread when the game is first shown. */
    fun start() {
        if (editor != null) return
        if (!champion.exists()) champion.writeText(STARTER)
        val vf = LocalFileSystem.getInstance().refreshAndFindFileByIoFile(champion)!!
        val doc = FileDocumentManager.getInstance().getDocument(vf)!!
        // the real IDE editor, read-only, so the champion's code looks exactly like code in the IDE
        quiet(vf)
        val ed = EditorFactory.getInstance().createEditor(doc, project, vf, true)
        ed.settings.apply { isLineNumbersShown = true; isFoldingOutlineShown = false; additionalLinesCount = 0; isUseSoftWraps = true }
        Booth.readableComments(ed); ed.colorsScheme.editorFontSize = 22
        editor = ed
        Disposer.register(this) { EditorFactory.getInstance().releaseEditor(ed) }
        // second real editor for the challenger's code, shown while it fights
        val challDoc = EditorFactory.getInstance().createDocument("")
        val ced = EditorFactory.getInstance().createEditor(challDoc, project, vf.fileType, true)
        ced.settings.apply { isLineNumbersShown = true; isFoldingOutlineShown = false; additionalLinesCount = 0; isUseSoftWraps = true }
        Booth.readableComments(ced); ced.colorsScheme.editorFontSize = 22
        challEditor = ced
        // ready screen: the challenger side is never an empty editor (review r2: "empty challenger editor on ready screen")
        WriteCommandAction.runWriteCommandAction(project) { challDoc.setText("// your bot goes here\n// Junie writes two changes to the champion's code.\n// Press A or B: the one you pick fights for 20 s.\n") }
        Disposer.register(this) { EditorFactory.getInstance().releaseEditor(ced) }
        Disposer.register(this) { visitorEditor?.let { EditorFactory.getInstance().releaseEditor(it) } }
        // a read-only viewer for Junie's session: plain text, no gutter, as big as the code
        val sed = EditorFactory.getInstance().createViewer(EditorFactory.getInstance().createDocument(""), project)
        sed.settings.apply { isLineNumbersShown = false; isFoldingOutlineShown = false; additionalLinesCount = 0; isUseSoftWraps = false; isCaretRowShown = false; isLineMarkerAreaShown = false }
        sed.colorsScheme.editorFontSize = 20
        sessionEditor = sed
        Disposer.register(this) { EditorFactory.getInstance().releaseEditor(sed) }
        foldHeader(ed, comments = true)
        champTrace = LineTrace(ed, Booth.GOLD, beam(0))
        challTrace = LineTrace(ced, Booth.CORAL, beam(1))
        // layout (the art direction notes): fight band on top, the two real editors under it, a ticker at the bottom
        // each code pane: a real IDE editor-tab row (JBEditorTabs, file-type icon, tinted by role; review r3: "no file tabs on the code panes"),
        // then the name plate as a banner, then the real editor
        fun pane(head: JBLabel, comp: java.awt.Component, file: String, tint: Color, foot: JBLabel? = null, tab: (com.intellij.ui.tabs.TabInfo) -> Unit) = JPanel(BorderLayout()).apply {
            background = Booth.ISLAND; border = javax.swing.BorderFactory.createMatteBorder(8, 8, 8, 8, Booth.STAGE)
            val body = JPanel(BorderLayout()).apply { background = Booth.ISLAND
                add(head.apply { border = javax.swing.BorderFactory.createEmptyBorder(8, 12, 8, 12) }, BorderLayout.NORTH); add(comp, BorderLayout.CENTER)
                foot?.let { add(it.apply { border = javax.swing.BorderFactory.createEmptyBorder(6, 12, 8, 12) }, BorderLayout.SOUTH) } }
            val tabs = com.intellij.ui.tabs.impl.JBEditorTabs(project, this@Game)
            val info = com.intellij.ui.tabs.TabInfo(body).setText(file).setTabColor(tint)
                .setIcon(com.intellij.openapi.fileTypes.FileTypeManager.getInstance().getFileTypeByFileName(file).icon)
            tabs.addTab(info); tab(info)
            add(tabs.component, BorderLayout.CENTER)
        }
        val editors = JBSplitter(false, 0.5f).apply {
            firstComponent = pane(title, ed.component, "bot.js", Color(0x3A3220), grave) { champTab = it }.also { champPane = it }
            secondComponent = pane(challTitle, challHost.apply { isOpaque = false; add(ced.component, BorderLayout.CENTER) }, "your-bot.js", Color(0x3E2226)) { challTab = it } }
        ticker.apply {
            background = Color(0xFFD23D); border = javax.swing.BorderFactory.createEmptyBorder(10, 24, 10, 24)
            add(JPanel(java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 12, 0)).apply { isOpaque = false; add(liveChip); add(junieNote.apply { foreground = Booth.STAGE; font = Booth.mono(Font.BOLD, 20f) }) }, BorderLayout.WEST)
            add(recent, BorderLayout.CENTER)
            add(nextButton, BorderLayout.EAST)
        }
        root.background = Booth.STAGE
        // in the real IDE frame the toolbar, tab row and status bar take ~120 px: the arena gets a larger share so the pop words keep their size (08.12 run31)
        // a layer over arena + editors draws the beam from the fired line to its fighter (Beams)
        root.add(javax.swing.JLayer(JBSplitter(true, baseSplit).apply { firstComponent = arena; secondComponent = editors }.also { vsplit = it }, beams), BorderLayout.CENTER)
        // the first ready screen has the same arena height as every later one (live run 18.12: before the first fight the arena sat at the
        // fight split, ~50 px shorter, so the A/B keys and the YOUR CARD rail jumped down after visitor 1)
        // fight split. On every resize between fights, not only the first: the first one comes while the tool window is still small,
        // and a proportion worked out for that height fell back to the fight split (second live run 18.12, 00_ready unchanged).
        vsplit?.addComponentListener(object : java.awt.event.ComponentAdapter() {
            override fun componentResized(e: java.awt.event.ComponentEvent) {
                if (e.component.height > 0 && !fighting && choosing == null && arena.choice == null) tallArena(true)
            }
        })
        // the IDE status bar keeps its native height (08.12 run36: a 64-px ticker was clipped to ~20 px), so the big ticker stays at the bottom
        // of the arena tab and a native-height mirror goes into the status bar (TickerWidget, AD_R2 §6 fallback). The staff-only button leaves the visitor's view.
        if (System.getProperty("aor.frame") == "ide") nextButton.isVisible = false
        root.add(ticker, BorderLayout.SOUTH)
        // at the booth there is no button to find: A, B or Space starts the next round
        for (k in listOf(java.awt.event.KeyEvent.VK_A, java.awt.event.KeyEvent.VK_B, java.awt.event.KeyEvent.VK_SPACE))
            root.registerKeyboardAction({ press(k) }, javax.swing.KeyStroke.getKeyStroke(k, 0), javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW)
        // staff key M: fight sounds off / on for the day (ADV-WOW-8)
        root.registerKeyboardAction({ val m = Sfx.toggle(); junieNote.text = if (m) "Sound off (M turns it back on)." else "Sound on." },
            javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_M, 0), javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW)
        idle.start()
        showChampion(null)
        prepareNext()
        arena.setBanner("GET READY", ReadyCopy.first(ReadyCopy.junieOnline()), Booth.MUTED)
        headerBetweenFights()
        showSession()
    }

    /** The ready screen's right pane: Junie's real session for the next visitor, step by step as lane.js writes it
     *  (review r8 ADV-01-3: "Junie is a status-bar sentence; nobody sees it work"). Off during the choice and the fight. */
    private fun showSession() {
        val sed = sessionEditor ?: return
        if (fighting || choosing != null || crowning) return
        sessionOn = true
        champPane?.isVisible = true
        host(sed)
        challTab?.setText("junie · next pair")?.setTabColor(Color(0x22331F))
        renderSession()
    }

    private fun renderSession() {
        if (!sessionOn) return
        val sed = sessionEditor ?: return
        // only the newest rows that fit whole: a row cut in half at the top looked broken (09.12 frame 04, shorter pane after a result)
        val fit = (sed.scrollingModel.visibleArea.height / sed.lineHeight).takeIf { it > 0 } ?: 8
        // review r9: failed runs ("stopped at the 45-s limit", "not used: missing file") were red rows on the fan's first screen;
        // they fold into one grey "N drafts not used" row (JunieSession.view)
        val done = next?.isDone == true
        val all = JunieSession.read(File(work, "next/session.jsonl"))
        val rows = (if (done) JunieSession.folded(all, next?.getNow(null)?.takeIf { it.source == "LIVE" }?.secs) else JunieSession.view(all)).takeLast(fit)
        challTitle.foreground = if (done) Booth.LIVE else Booth.TEXT
        challTitle.text = if (done) "  JUNIE · the next pair is ready · press A or B"
            else if (ReadyCopy.junieOnline() && !JunieSession.offline(all)) "  JUNIE · writing the next pair · ${(System.currentTimeMillis() - writingSince) / 1000} s"
            else "  JUNIE · offline · picking the next pair from the reserve · ${(System.currentTimeMillis() - writingSince) / 1000} s"
        val text = rows.joinToString("\n") { JunieSession.line(it) }
        if (sed.document.text == text) return
        ui {
            if (!sessionOn) return@ui
            WriteCommandAction.runWriteCommandAction(project) { sed.document.setText(text) }
            sed.markupModel.removeAllHighlighters()
            var at = 0
            for (r in rows) {
                val len = JunieSession.line(r).length
                fun paint(from: Int, to: Int, c: Color, bold: Boolean = false) = sed.markupModel.addRangeHighlighter(at + from, at + to, HighlighterLayer.SELECTION - 1,
                    TextAttributes().apply { foregroundColor = c; if (bold) fontType = Font.BOLD }, com.intellij.openapi.editor.markup.HighlighterTargetArea.EXACT_RANGE)
                paint(0, JunieSession.TIME_COLS, Booth.DIM)
                if (r.diff) {   // a diff row: green "+" on a green band, the code in the editor's own colours
                    sed.markupModel.addRangeHighlighter(at + JunieSession.TIME_COLS, at + len, HighlighterLayer.SELECTION - 2,
                        TextAttributes().apply { backgroundColor = Color(0x1E3A28) }, com.intellij.openapi.editor.markup.HighlighterTargetArea.EXACT_RANGE)
                    paint(JunieSession.TIME_COLS, JunieSession.TIME_COLS + 1, Booth.LIVE, true)
                    paint(JunieSession.TIME_COLS + 2, len, Booth.TEXT)
                } else paint(JunieSession.TIME_COLS, len, if (r.good) Booth.LIVE else if (r.note) Booth.DIM else Booth.TEXT, r.ready)
                at += len + 1
            }
            sed.scrollingModel.scrollVertically(0)
        }
    }

    /** One line for the IDE status bar: Junie's state and the last results. */
    fun statusLine(): String = "${liveChip.text.trim()} · ${junieNote.text.replace("Junie is ", "").trim()}   ${recent.text}"

    private var evictTimer: javax.swing.Timer? = null
    private var evictBanner: com.intellij.openapi.editor.Inlay<*>? = null
    /** When the last eviction beat started (dev autoplay shoots it mid-beat). */
    @Volatile var evictAt = 0L

    /** [evict]: the struck tag and its "OUT · LEO · held 4 min" line, when this repaint is a new title (the eviction beat). */
    private fun showChampion(newLine: Int?, evict: Pair<String, String>? = null) {
        evictTimer?.stop(); evictTimer = null
        evictBanner?.let { if (it.isValid) Disposer.dispose(it) }; evictBanner = null
        val ed = editor
        val credit = ed?.let { lineage.credit(it.document.text) }.orEmpty()
        titleVariants = ChampTitle.variants(champName, credit, reignLine().lowercase()); fitTitle()   // the file name is in the tab now
        refreshTicker()
        val out = lineage.graveyard().take(4)
        grave.isVisible = out.isNotEmpty()
        grave.text = "OUT   " + out.joinToString("   ·   ") { "${it.tag} ${it.from}–${it.to}" }
        ed ?: return
        champTrace?.reset()
        ed.markupModel.removeAllHighlighters()
        if (newLine != null && newLine < ed.document.lineCount) {
            ed.markupModel.addLineHighlighter(newLine, HighlighterLayer.SELECTION - 1,
                TextAttributes().apply { backgroundColor = Color(0x3E2226) })
        }
        // every fan's line wears its author's tag; the newest one points at itself. Tags only, no times: a time made the pill
        // run past the line end (review r3: "← JUN · 01:41" was clipped); times live in the graveyard.
        ed.inlayModel.getAfterLineEndElementsInRange(0, ed.document.textLength).forEach { Disposer.dispose(it) }
        for ((i, a) in lineage.authors(ed.document.text)) if (i < ed.document.lineCount) {
            if (i == newLine && evict != null) { playEviction(ed, i, evict.first, evict.second, a.tag); continue }
            ed.inlayModel.addAfterLineEndElement(ed.document.getLineEndOffset(i), true, if (i == newLine) NameTag("← ${a.tag}") else NameTag(a.tag, Booth.DIM))
        }
    }

    /** One inlay on the new line, repainted ~40 ms apart through Eviction's frames; it settles as the ordinary newest tag. */
    private fun playEviction(ed: Editor, line: Int, oldTag: String, out: String, newTag: String) {
        // r10b 03 ADV-03-4: the same beat, big, in the top arena over the champion card (the QR stays beside it)
        val doc = ed.document
        fun at(n: Int) = if (n < doc.lineCount) doc.charsSequence.subSequence(doc.getLineStartOffset(n), doc.getLineEndOffset(n)).toString().substringBefore("//").trim() else ""
        val replaced = out.startsWith("OUT · ")
        // r10c 03 ADV-03-2: the lines in words on the plate (the code was cut before its move word); the code stays in the pane below
        fun said(code: String) = HabitCopy.words(code) ?: code
        arena.plate = ArenaPanel.TitlePlate(
            if (replaced) "$newTag'S LINE TOOK ${oldTag}'S PLACE" else "$newTag'S LINE NOW RUNS FIRST",
            said(at(line)), newTag, said(if (replaced) out.removePrefix("OUT · ") else at(line + 1)), if (replaced) "OUT" else "then $oldTag's", replaced)
        val tag = EvictTag(oldTag)
        val inlay = ed.inlayModel.addAfterLineEndElement(ed.document.getLineEndOffset(line), true, tag) ?: return
        // the same beat, big, in a band under the new line (r10: the pill alone was unreadable at 2 m)
        val text = ed.document.charsSequence
        var first = ed.document.getLineStartOffset(line)
        while (first < ed.document.getLineEndOffset(line) && text[first].isWhitespace()) first++
        val banner = EvictBanner(Eviction.banner(0, oldTag, out, newTag)!!, ed.offsetToXY(first).x)
        val band = ed.inlayModel.addBlockElement(ed.document.getLineEndOffset(line), true, false, 0, banner)
        evictBanner = band
        val start = System.currentTimeMillis(); evictAt = start
        var logged = false
        evictTimer = javax.swing.Timer(40) {
            val t = System.currentTimeMillis() - start
            val f = Eviction.frame(t, oldTag, out, newTag)
            if (f != tag.frame) { tag.frame = f; if (inlay.isValid) inlay.update() }
            if (f.look == Eviction.Look.DONE && !logged) { logged = true; thisLogger().warn("AOR evict: $out → $newTag done in $t ms") }
            val b = Eviction.banner(t, oldTag, out, newTag)
            if (b != null && b != banner.now) { banner.now = b; if (band?.isValid == true) band.repaint() }
            if (b == null || !inlay.isValid) {
                band?.let { if (it.isValid) Disposer.dispose(it) }; if (evictBanner === band) evictBanner = null
                evictTimer?.stop()
            }
        }.apply { start() }
    }

    /** The eviction beat at [Eviction.BANNER_SCALE]× the code: "NOW ABOVE SAM" (gold) or "OUT · SAM" (struck, coral), then
     *  "← DAN" on the newest tag's coral pill, in a gold-edged band under the new line, from the line's own indent. */
    private class EvictBanner(var now: Eviction.Banner, private val indentX: Int) : com.intellij.openapi.editor.EditorCustomElementRenderer {
        private fun font(ed: Editor) = Booth.mono(Font.BOLD, ed.colorsScheme.editorFontSize * Eviction.BANNER_SCALE)
        // the visible width, not the content's: at creation the content can be narrower (fix_run3: the band stopped mid-pane)
        override fun calcWidthInPixels(inlay: com.intellij.openapi.editor.Inlay<*>): Int =
            maxOf(inlay.editor.scrollingModel.visibleArea.width, inlay.editor.contentComponent.width, 1)
        override fun calcHeightInPixels(inlay: com.intellij.openapi.editor.Inlay<*>): Int =
            (inlay.editor.contentComponent.getFontMetrics(font(inlay.editor)).height * 1.5).toInt()
        override fun paint(inlay: com.intellij.openapi.editor.Inlay<*>, g: java.awt.Graphics, r: java.awt.Rectangle, attrs: TextAttributes) {
            val g2 = g.create() as java.awt.Graphics2D
            try {
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
                g2.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
                g2.color = Color(0x2A2416); g2.fillRect(r.x, r.y + 3, r.width, r.height - 6)
                g2.color = Booth.GOLD; g2.fillRect(r.x, r.y + 3, 6, r.height - 6)
                g2.font = font(inlay.editor)
                val fm = g2.fontMetrics
                val base = r.y + (r.height + fm.ascent - fm.descent) / 2
                var x = r.x + maxOf(indentX, 24)
                val n = now
                g2.color = when { n.new.isEmpty() && !n.old.contains(" ") -> Booth.DIM; n.struck -> Booth.CORAL; else -> Booth.GOLD }
                g2.drawString(n.old, x, base)
                if (n.struck) {
                    val name = n.old.removePrefix("OUT · ").substringBefore(" · ")
                    val x0 = x + fm.stringWidth("OUT · ")
                    g2.stroke = java.awt.BasicStroke(4f)
                    val y = base - fm.ascent / 3
                    g2.drawLine(x0, y, x0 + fm.stringWidth(name), y)
                }
                x += fm.stringWidth(n.old) + fm.stringWidth("  ")
                if (n.new.isNotEmpty()) {
                    val w = fm.stringWidth(n.new) + 32
                    g2.color = Booth.CORAL; g2.fillRoundRect(x, r.y + 8, w, r.height - 16, 14, 14)
                    g2.color = Booth.STAGE; g2.drawString(n.new, x + 16, base)
                }
            } finally { g2.dispose() }
        }
    }

    /** The tag during the eviction beat: old tag on its own pill, struck in red with the OUT line, then the new tag typing in gold. */
    private class EvictTag(old: String) : com.intellij.openapi.editor.EditorCustomElementRenderer {
        var frame = Eviction.Frame(old, Eviction.Look.OLD)
        private fun font(inlay: com.intellij.openapi.editor.Inlay<*>) = Booth.mono(Font.BOLD, inlay.editor.colorsScheme.editorFontSize.toFloat())
        override fun calcWidthInPixels(inlay: com.intellij.openapi.editor.Inlay<*>): Int =
            inlay.editor.contentComponent.getFontMetrics(font(inlay)).stringWidth(frame.text) + 24
        override fun paint(inlay: com.intellij.openapi.editor.Inlay<*>, g: java.awt.Graphics, r: java.awt.Rectangle, attrs: TextAttributes) {
            val g2 = g as java.awt.Graphics2D
            g2.color = when (frame.look) { Eviction.Look.OLD -> Booth.DIM; Eviction.Look.STRUCK -> Booth.STAGE; Eviction.Look.TYPING -> Booth.GOLD; Eviction.Look.DONE -> Booth.CORAL }
            g2.fillRoundRect(r.x + 8, r.y + 2, r.width - 8, r.height - 4, 8, 8)
            g2.font = font(inlay)
            val base = r.y + (r.height + g2.fontMetrics.ascent - g2.fontMetrics.descent) / 2
            val out = frame.text.startsWith("OUT · ")   // "OVER · TOM" (an inserted line) is gold and never struck: nothing left
            g2.color = if (frame.look == Eviction.Look.STRUCK) (if (out) Booth.CORAL else Booth.GOLD) else Booth.STAGE
            g2.drawString(frame.text, r.x + 16, base)
            if (frame.look == Eviction.Look.STRUCK && out) {
                // the strike runs across the old tag's name only, not the "held" part: the name is what got evicted
                val name = frame.text.removePrefix("OUT · ").substringBefore(" · ")
                val x0 = r.x + 16 + g2.fontMetrics.stringWidth("OUT · ")
                g2.stroke = java.awt.BasicStroke(2f)
                val y = base - g2.fontMetrics.ascent / 3
                g2.drawLine(x0, y, x0 + g2.fontMetrics.stringWidth(name), y)
            }
        }
    }

    private fun refreshTicker() {
        val lines = Journal.ticker(journal)
        recent.text = if (lines.isEmpty()) "NO CODING · PRESS A OR B · BEAT $champName" else lines.joinToString("   ·   ")
    }

    private fun ui(r: () -> Unit) = ApplicationManager.getApplication().invokeLater(r)

    private var writing: javax.swing.Timer? = null   // live seconds while Junie works (review r1: status bar "… 11 s")
    private val junieNote = JBLabel().apply { font = font.deriveFont(Font.PLAIN, 13f); foreground = JBColor.GRAY }

    private fun prepareNext(championText: String = champion.readText(), defenses: Int = reign) {
        nextButton.isEnabled = false
        // live run 18.12 (no token): the ticker said "JUNIE · Junie is writing the next pair… 24 s" while the pane said Junie was offline
        // 21.12: with a token but no network the lane says so in its session, and the ticker, chip and banner follow it
        var online = ReadyCopy.junieOnline()
        junieNote.text = ReadyCopy.writing(online); liveChip.text = if (online) " JUNIE " else " RESERVE "
        val began = System.currentTimeMillis()
        writingSince = began
        writing?.stop()
        writing = javax.swing.Timer(500) {
            // review r8 ADV-13-3: the line Junie just wrote, live, while the crowd watches the fight (JunieSession.wrote)
            val session = JunieSession.read(File(work, "next/session.jsonl"))
            if (online && JunieSession.offline(session)) {
                online = false; liveChip.text = " RESERVE "; liveChip.background = Booth.DIM
                if (arena.bannerText == "GET READY") arena.setSub(ReadyCopy.first(false)) else if (arena.subText == ReadyCopy.sub(null, true)) arena.setSub(ReadyCopy.sub(null, false))
            }
            val wrote = JunieSession.wrote(session)
            junieNote.text = "${ReadyCopy.writing(online)} ${(System.currentTimeMillis() - began) / 1000} s" + (wrote?.let { "  ·  $it" } ?: "")
            renderSession()
        }.apply { start() }
        val out = File(work, "next")
        val champCopy = File(work, "champion_for_next.js").also { it.writeText(championText) }
        arena.stepTwo = "YOU ACCEPT ONE"   // the moves of the pair that was, not the one being written
        next = CompletableFuture.supplyAsync {
            runCatching { Engine.preparePair(home, champCopy, lastFight, out, defenses) }.onFailure { thisLogger().warn("AOR lane failed", it) }.getOrNull()
        }.whenComplete { offer, _ ->
            ui {
                writing?.stop()
                renderSession()
                if (offer == null) { junieNote.text = "Junie had no pair this time. Press Next visitor to ask again.  "; nextButton.isEnabled = !fighting; next = null }
                else { arena.stepOne = if (offer.source == "LIVE" || offer.source == "CACHED") "JUNIE WRITES 2 CHANGES" else "THE ARENA WRITES 2 CHANGES"
                       arena.stepTwo = HabitCopy.stepTwo(offer.condA, offer.condB, offer.tagA, offer.tagB)
                       liveChip.text = " ${offer.source} "; liveChip.background = if (offer.source == "LIVE") Booth.LIVE else Booth.DIM
                       junieNote.text = when (offer.source) {   // say where the pair came from (review r5: CACHED pairs said "Junie took 8 s")
                           "LIVE" -> "Next pair ready · Junie wrote it live, written and tested in ${"%.0f".format(offer.secs)} s"
                           "CACHED" -> "Next pair ready · written by Junie earlier, tested here"
                           else -> "Next pair ready · tested by the arena" }
                       // the ready banner may have gone up while Junie was still writing: say who wrote the pair now (09.12 frames, r9 05_ready)
                       if (!busy() && ReadyCopy.refresh(arena, beatLine(), offer.source)) headerBetweenFights()
                       if (!fighting && !crowning) { nextButton.isEnabled = true } }
                listeners.forEach { it() }
            }
        }
    }

    private var choosing: ((Int) -> Unit)? = null
    private var champPane: JPanel? = null
    private var champTab: com.intellij.ui.tabs.TabInfo? = null
    private var challTab: com.intellij.ui.tabs.TabInfo? = null
    private var hunkRows: List<Int> = emptyList()

    /** The only booth keys: A or B picks during the choice; A, B or Space starts the next round otherwise. */
    fun press(keyCode: Int) {
        val letter = when (keyCode) { java.awt.event.KeyEvent.VK_A -> 1; java.awt.event.KeyEvent.VK_B -> 2; java.awt.event.KeyEvent.VK_SPACE -> 0; else -> return }
        if (choosing != null) { if (letter > 0) pick(letter) } else if (nextButton.isEnabled) playRound()
    }

    /** A or B from the booth keyboard (or dev autoplay) while the choice is on screen. */
    fun pick(k: Int) { choosing?.invoke(k) }

    /** The 10-s choice, in the main layout (review r2 §10): the arena band shows the stake and the two sentences,
     *  the code below is the champion's bot.js with Junie's two changes as inline hunks A and B. */
    fun playRound() {
        if (choosing != null || System.currentTimeMillis() < resultUntil) return
        endWall()
        val offer = next?.getNow(null)
        if (offer == null) { prepareNext(); return }
        nextButton.isEnabled = false
        if (taping) return
        idle.stop(); arena.stopReplay(); arena.qr = null; arena.card = null; arena.pick = null; tallArena(false)
        sessionOn = false
        showHunks(offer)
        // READ THE CHAMP (review r9 P0): 2 s of the champion showing its habit, under the habit line, before the 10-s clock
        val habitLine = offer.habit?.replace("{who}", champName)
        val tape = offer.tape
        if (tape != null && habitLine != null) {
            taping = true
            // r10 K2: the tape's other bot is the plain starter, "you" in the habit line; it wore the last visitor's name (or TOM's own)
            arena.setHeader(champName, "THE CHAMPION", "YOU", "A PLAIN BOT", 150); arena.challJersey = "?"   // 19.12 run: the plain bot wore "DOT"
            arena.firedByA = tagsOf(champion.readText()); arena.firedByB = null   // the plain bot's label names no one
            arena.replayEnd(tape, "WATCH · $habitLine", pops = false) { taping = false; headerBetweenFights(); offerChoice(offer) }
        } else offerChoice(offer)
    }

    /** true while the habit tape plays: a second press must not start the round twice */
    private var taping = false

    /** the offer on screen now (dev autoplay's film script reads its test results) */
    @Volatile var lastOffer: Offer? = null
    /** dev autoplay's film script: the champion's code and the result of the last fight, as fought (read-only) */
    @Volatile var lastFightRun: Pair<String, FightResult>? = null

    fun championCode(): String = champion.readText()
    /** whose line each branch of [bot] is, by 0-based index (fans only; the starter's lines are absent = KAI) */
    private fun tagsOf(bot: String): Map<Int, String> = lineage.authors(bot).mapValues { it.value.tag }
    /** the visitor's changed line in the challenger, 0-based, for the fight on now (null: none) */
    private var challLine: Int? = null
    /** dev autoplay's film script: the lines of [bot] (the champion's code now by default) that [fan] brought in, by index */
    fun linesBy(fan: String, bot: String = champion.readText()): Map<Int, String> =
        bot.split("\n").let { l -> lineage.authors(bot).filterValues { it.tag == fan }.keys.associateWith { Lineage.key(l[it]) } }

    private fun offerChoice(offer: Offer) {
        lastOffer = offer
        // review r8 ADV-13-2: say the pair was tested (the lane fought both in 5 test fights before showing them); r9 (hound S3):
        // "both tested ✓" read as "both passed" while B won 0 of 5 on four offers, so it says what was done, not how it went
        // fix_run12 visitor 8: with no pair that decides the fight, the lane offers one that does not (LIVE, wa = wb = 0) and the
        // screen said nothing, so the fan's pick could not win and no one was told. Say it before the press, honestly.
        val tried = HabitCopy.stake(champName, offer.matters, offer.winA, offer.winB)
        val sub = when (offer.source) {
            "LIVE" -> "NO CODING · Junie wrote both just now · $tried · yours fights $champName"
            "CACHED" -> "NO CODING · Junie wrote both earlier · $tried · yours fights $champName"
            else -> "NO CODING · the arena's own changes · $tried · yours fights $champName"
        }
        val c = ArenaPanel.Choice(champName, offer.whyA, offer.whyB, sub, 100, habit = offer.habit, tagA = offer.tagA, tagB = offer.tagB, condA = offer.condA, condB = offer.condB)
        arena.choice = c
        val shown = System.currentTimeMillis()
        lateinit var tick: javax.swing.Timer
        fun decide(k: Int, timedOut: Boolean) {
            if (choosing == null) return
            choosing = null; tick.stop(); c.picked = k; arena.repaint()
            val ms = System.currentTimeMillis() - shown
            markPicked(k)
            javax.swing.Timer(700) { arena.choice = null; fight(offer, k, timedOut, ms) }.apply { isRepeats = false; start() }
        }
        tick = javax.swing.Timer(100) { c.left--; arena.repaint(); if (c.left <= 0) decide(if (Math.random() < 0.5) 1 else 2, true) }
        choosing = { k -> decide(k, false) }
        tick.start()
    }

    private fun showHunks(offer: Offer) {
        val ced = challEditor ?: return
        val base = champion.readLines()
        val ca = Engine.change(base, offer.a.readLines()); val cb = Engine.change(base, offer.b.readLines())
        val both = listOf(ca to 1, cb to 2)
        val rows = mutableListOf<Pair<String, Int>>()   // kind: 0 base, 1/2 hunk A/B, -1/-2 the champion line A/B would replace
        for ((i, l) in base.withIndex()) {
            for ((ch, k) in both) if (ch != null && ch.replaces == null && ch.at == i) rows += ch.line to k
            val rep = both.filter { it.first?.replaces == i }
            rows += l to (if (rep.isNotEmpty()) -rep.first().second else 0)
            for ((ch, k) in rep) rows += ch!!.line to k
        }
        for ((ch, k) in both) if (ch != null && ch.replaces == null && ch.at >= base.size) rows += ch.line to k
        hunkRows = rows.map { it.second }
        champPane?.isVisible = false
        host(ced)
        challTab?.setText("bot.js")?.setTabColor(Color(0x22331F))
        challTitle.text = "  bot.js · $champName's code with ${if (offer.source == "AUTO") "the arena's" else "Junie's"} two changes · press A or B"
        challTitle.foreground = Booth.TEXT
        WriteCommandAction.runWriteCommandAction(project) { ced.document.setText(rows.joinToString("\n") { it.first }) }
        challTrace?.reset()
        paintHunks(0)
        foldHeader(ced, 30)
        rows.indexOfFirst { it.second > 0 }.takeIf { it >= 0 }?.let { ced.scrollingModel.scrollTo(com.intellij.openapi.editor.LogicalPosition(it, 0), com.intellij.openapi.editor.ScrollType.CENTER) }
    }

    /** picked = 0: both hunks open; otherwise the picked hunk stays, the other is struck through (Accept / Reject on screen). */
    private fun paintHunks(picked: Int) {
        val ced = challEditor ?: return
        ced.markupModel.removeAllHighlighters()
        hunkRows.forEachIndexed { i, k ->
            if (i >= ced.document.lineCount) return@forEachIndexed
            val mine = k == picked || picked == 0
            when {
                k > 0 && mine -> ced.markupModel.addLineHighlighter(i, HighlighterLayer.SELECTION - 1,
                    TextAttributes().apply { backgroundColor = if (k == 1) Booth.A_HUNK else Booth.B_HUNK }).apply {
                    gutterIconRenderer = KeyCapIcon(if (k == 1) "A" else "B", if (k == 1) Booth.A_KEY else Booth.B_KEY) }
                k > 0 -> ced.markupModel.addLineHighlighter(i, HighlighterLayer.SELECTION + 3, TextAttributes().apply {
                    foregroundColor = Booth.DIM; effectType = com.intellij.openapi.editor.markup.EffectType.STRIKEOUT; effectColor = Booth.CORAL })
                // the champion line a change would replace: struck in its owner's colour on the owner's hunk tint, so it reads as
                // part of that change, not as a grey line between A and B (review r6 ADV-03-8, still open in r7 21_offer)
                k < 0 && (picked == 0 || -k == picked) -> ced.markupModel.addLineHighlighter(i, HighlighterLayer.SELECTION + 3, TextAttributes().apply {
                    backgroundColor = if (-k == 1) Booth.A_HUNK else Booth.B_HUNK
                    foregroundColor = Booth.DIM; effectType = com.intellij.openapi.editor.markup.EffectType.STRIKEOUT; effectColor = if (-k == 1) Booth.A_KEY else Booth.B_KEY })
            }
        }
    }

    private fun markPicked(k: Int) = paintHunks(k)

    /** Syntax colours yes, inspections no: a squiggle under "cooldown" reads as an error on a booth screen. */
    private fun quiet(vf: com.intellij.openapi.vfs.VirtualFile) {
        // booth IDE: no inlay hints (": string" after move(me, enemy) is noise for a visitor; 08.12 run28)
        com.intellij.codeInsight.hints.InlayHintsSettings.instance().let { if (it.hintsEnabledGlobally()) it.setEnabledGlobally(false) }
        com.intellij.psi.PsiManager.getInstance(project).findFile(vf)?.let {
            com.intellij.codeInsight.daemon.impl.analysis.HighlightLevelUtil.forceRootHighlighting(it, com.intellij.codeInsight.daemon.impl.analysis.FileHighlightingSetting.SKIP_INSPECTION)
        }
    }

    private fun host(ed: Editor) {
        challHost.removeAll(); challHost.add(ed.component, BorderLayout.CENTER); challHost.revalidate(); challHost.repaint()
    }

    /** The visitor's bot becomes a real file in the project (visitors/visitor-N.js), shown in a real IDE editor (review r2 #4). */
    private fun openVisitor(n: Int, text: String): Editor? {
        val f = File(dir, "visitors/visitor-$n.js").apply { parentFile.mkdirs(); writeText(text) }
        val vf = LocalFileSystem.getInstance().refreshAndFindFileByIoFile(f) ?: return null
        val doc = FileDocumentManager.getInstance().getDocument(vf) ?: return null
        visitorEditor?.let { EditorFactory.getInstance().releaseEditor(it) }
        quiet(vf)
        val ed = EditorFactory.getInstance().createEditor(doc, project, vf, true)
        ed.settings.apply { isLineNumbersShown = true; isFoldingOutlineShown = false; additionalLinesCount = 0; isUseSoftWraps = true }
        Booth.readableComments(ed); ed.colorsScheme.editorFontSize = 22
        visitorEditor = ed
        host(ed)
        foldHeader(ed, comments = true)
        challTrace = LineTrace(ed, Booth.CORAL, beam(1))
        return ed
    }

    private fun fight(offer: Offer, choice: Int, timedOut: Boolean, decideMs: Long) {
        champPane?.isVisible = true
        challTitle.foreground = Booth.CORAL
        val picked = if (choice == 2) offer.b else offer.a
        val letter = if (choice == 2) "B" else "A"
        val why = if (choice == 2) offer.whyB else offer.whyA
        round++
        // keep the challenger: the offer folder is overwritten by the next preparation
        val challenger = File(work, "challenger.js").also { picked.copyTo(it, overwrite = true) }
        val oldChampion = File(work, "champion_in_fight.js").also { champion.copyTo(it, overwrite = true) }
        val changed = oldChampion.readLines().let { old -> challenger.readLines().indices.firstOrNull { challenger.readLines()[it] != old.getOrNull(it) } }
        fighting = true
        CompletableFuture.supplyAsync { Engine.fight(home, oldChampion, challenger, Engine.liveSeed(round), reign) }.whenComplete { r, err ->
            ui {
                if (r == null) {
                    thisLogger().warn("AOR arena failed in round $round", err)
                    round--   // the failed round does not count: the next visitor gets this number
                    fighting = false; idle.restart()
                    arena.stopReplay(); arena.choice = null
                    arena.setBanner("THE FIGHT DID NOT HAPPEN", "Press A or B to try again", Booth.CORAL, keys = true)
                    junieNote.text = "The arena failed, no fight was played. Press A, B or Space."
                    challTitle.text = "  press A, B or Space to try again"
                    nextButton.isEnabled = true; return@ui
                }
                lastFight = Engine.describe(r)
                lastFightRun = oldChampion.readText() to r
                // one instant for the fight: its history line, the day's counts and the card's date (r10 F-9: a fight at 23:59:47
                // got a card dated the next day with no "TITLE #2", since the date and counts were taken later, past midnight)
                val foughtAt = Instant.now()
                history.appendText("$foughtAt visitor=$round pick=$letter timed_out=$timedOut decide_ms=$decideMs source=${offer.source} matters=${offer.matters} wa=${offer.winA ?: "-"} wb=${offer.winB ?: "-"} " +
                    "winner=${r.winner} reason=${r.reason} hp=${r.champHp}/${r.challHp} ticks=${r.ticks.size}\n")
                // a new title drops the dead copies of a condition (DeadBranches); the visitor's line stays and may move up
                val (newChampion, newLine) = if (r.challengerWon) DeadBranches.prune(challenger.readText(), changed) else oldChampion.readText() to null
                pendingCrown = if (r.challengerWon) oldChampion.readText() to newChampion else null
                prepareNext(newChampion, if (r.challengerWon) 0 else reign + 1) // Junie starts on the next pair while this fight plays
                val chText = challenger.readText()
                openVisitor(round, chText)
                challTab?.setText("visitor-$round.js")?.setTabColor(Color(0x3E2226))
                challTitle.text = "CHALLENGER · visitor $round · change $letter · ${offer.source}"
                // team playtest: "so the fight is pressing the same line many times?" The footer still said PRESS A OR B during the fight
                // and the ×N counters read as presses. During the fight: hands off, the bots fight by their code; the visitor's line wears a pill.
                recent.text = "HANDS OFF · THE BOTS FIGHT ON THEIR OWN · ×N = HOW OFTEN A LINE MOVED ITS BOT"
                visitorEditor?.let { ve -> changed?.takeIf { it < ve.document.lineCount }?.let { c ->
                    ve.inlayModel.addAfterLineEndElement(ve.document.getLineEndOffset(c), true, NameTag("← YOU")) } }
                champTrace?.reset(); challTrace?.reset(); champTrace?.arm(); challTrace?.arm()
                arena.challJersey = letter   // the coral brawler wears the change it fights with, then the visitor's tag
                arena.lineage = (listOf("KAI") + Journal.titles(journal)).let { l -> if (l.last() != champName) l + champName else l }   // r10c 03 ADV-03-6
                // the fired labels name whose line fired (film review r11): the champion's fans by the lineage, the visitor's own line
                // YOU until the tag is typed (as the "← YOU" pill on it), the lines the challenger kept from the champion as theirs
                challLine = changed
                arena.firedByA = tagsOf(oldChampion.readText())
                arena.firedByB = tagsOf(chText) + listOfNotNull(changed?.let { it to "YOU" })
                fightArena()
                arena.play(r, champName, reignLine(), "VISITOR $round", "\"$why\"",
                    onTick = { t -> champTrace?.fired(t.aLine); challTrace?.fired(t.bLine) }) {
                    fighting = false
                    idle.restart()
                    if (r.challengerWon) reign = 0 else reign++
                    val winLine = (if (r.challengerWon) Engine.changedLine(oldChampion, challenger) else "").substringBefore("//").trim()
                    // READ THE CHAMP: say why, from what the picked option does when the champion shows its habit
                    val because = HabitCopy.because(champName, if (choice == 2) offer.tagB else offer.tagA, r.challengerWon)
                    if (r.challengerWon) arena.setBanner("NEW CHAMPION", because ?: "visitor $round took the title with change $letter", Booth.CORAL, winLine)
                    else if (r.reason == "standoff") arena.setBanner("STANDOFF", "no blow in 5 s · $champName keeps the title", Booth.MUTED)
                    // both at 0 hp: the arena gives a tie to the champion (arena.js); never "DEFENDS 0–0" (review r9 hound S6)
                    else if (r.champHp <= 0 && r.challHp <= 0) arena.setBanner("DOUBLE KO", "$champName keeps the title · a tie goes to the champion", Booth.GOLD)
                    else arena.setBanner("$champName DEFENDS ×$reign", HabitCopy.lesson(champName, if (choice == 2) offer.winA else offer.winB,
                        if (choice == 2) offer.condA else offer.condB, if (choice == 2) offer.tagA else offer.tagB) ?: because ?: "$champName holds the title · next: press A or B", Booth.GOLD)
                    resultUntil = System.currentTimeMillis() + 6000
                    // review r7: ONE outcome record for every line of the result and the next ready screen (cards, QR, caption, header)
                    val kind = if (r.challengerWon) "won" else if (r.reason == "standoff") "standoff" else "lost"
                    val champLine = if (r.challengerWon) null else championLine(r, oldChampion)
                    // r10c 05 (fact row 11): the champion's box shows the line that fired, often another fan's; say whose it is
                    val heldBy = champLine?.let { lineage.authors(oldChampion.readText())[it.first]?.tag }?.takeIf { it != champName }
                    val heldWhy = champLine?.second?.substringAfter("//", "")?.trim().orEmpty().let { w -> if (heldBy == null) w else "$heldBy's line held${if (w.isEmpty()) "" else ": $w"}" }
                    val day = Journal.today(history.readLines(), now = foughtAt) // this visitor's number today, which title of the day
                    val o = Outcome(round, "VISITOR $round", letter, why, Engine.changedLine(oldChampion, challenger), kind, r.champHp, r.challHp, champName,
                        reign, Engine.tired(reign), "%.1f".format(r.ticks.size / 10.0), champLine?.second.orEmpty().substringBefore("//"), heldWhy, offer.source,
                        fired = changed?.let { c -> r.ticks.count { it.bLine?.substringBefore(':') == "${c + 1}" } } ?: -1,
                        today = day.first, titleToday = day.second, holdersBefore = listOf("KAI") + Journal.titles(journal),
                        strip = changed?.let { c -> Outcome.strip(r.ticks.map { it.bLine?.substringBefore(':') == "${c + 1}" }) }.orEmpty(),
                        replaced = if (!r.challengerWon) "" else Engine.change(oldChampion.readLines(), challenger.readLines())?.replaces?.let { oldChampion.readLines().getOrNull(it) }.orEmpty(),
                        habitTag = (if (choice == 2) offer.tagB else offer.tagA)?.replace("{who}", champName).orEmpty(),
                        foughtOn = foughtAt.atZone(java.time.ZoneId.systemDefault()).toLocalDate())
                    if (!r.challengerWon) o.lesson = HabitCopy.lesson(champName, if (choice == 2) offer.winA else offer.winB,
                        if (choice == 2) offer.condA else offer.condB, if (choice == 2) offer.tagA else offer.tagB).orEmpty()
                    if (!r.challengerWon) o.lessonCode = HabitCopy.lessonCode(if (choice == 2) offer.winA else offer.winB, if (choice == 2) offer.condA else offer.condB)
                    outcome = o
                    showOutcome(o)
                    tallArena(true)   // room for the visitor's QR at 6 px per module (review r7 change 2)
                    // after the hold (and after the initials, however long they take) the ready screen, with the card in the corner for 10 s
                    val gen = ++resultGen
                    lateinit var toReady: javax.swing.Timer
                    toReady = javax.swing.Timer(6000) {
                        if (gen != resultGen || fighting || arena.choice != null) return@Timer
                        if (crowning || System.currentTimeMillis() < resultUntil) { toReady.initialDelay = 300; toReady.restart(); return@Timer }
                        // review r8 ADV-WOW-7: the last 4 s of the fight at 2×, then the ready title rises in; the card waits in the corner
                        headerBetweenFights(); arena.cardToCorner(14_000); showSession()
                        arena.replayEnd(r, "REPLAY · 2× · ${o.rival} vs ${o.tag}") { if (gen == resultGen && !fighting && arena.choice == null) arena.setBanner(beatLine(), readySub(), keys = true) }
                    }.apply { isRepeats = false; start() }
                    // the fight ends inside a Swing timer, which is not a write-safe context: write the new code through the IDE queue,
                    // then light up its line (07.12 runs 12–13: "Write-unsafe context" on New Champion)
                    // the editor below scrolls to the winning line and flashes its band twice (the visitor's file for a new champion: bot.js is being rewritten)
                    // every visitor types a tag, winner or not, so no card says VISITOR n (review r7 change 4)
                    crowning = true; nextButton.isEnabled = false   // no next round until the tag is in
                    if (r.challengerWon) { changed?.let { challTrace?.flash(it) }; writeChampion(newChampion) { showChampion(newLine); tagPlayer(o, newLine) } }
                    else { showChampion(null); champLine?.let { champTrace?.flash(it.first) }; ui { tagPlayer(o, null) } }
                    listeners.forEach { it() }
                }
            }
        }
    }

    /** Every name that has held the title here, the starter included. */
    private fun takenNames(): Set<String> =
        (Journal.names(if (history.exists()) history.readLines() else emptyList()).values + "KAI").toSet()

    /** Puts [o] on screen: the champion card, the visitor's card, their QR and caption, the header sub-lines, all from [o]. */
    private fun showOutcome(o: Outcome) {
        arena.card = o.championCard(); arena.pick = o.pickCard()
        arena.qrCaption = o.caption(); arena.qr = Qr.of(o.cardUrl())
        val (champSub, challSub) = o.headerSubs()
        arena.setResult(champSub, challSub, o.winnerSide)
        arena.renameChallenger(o.tag)
    }

    /** During the fight the brawlers get the height the code does not need: the editors keep every line of the longer
     *  file plus one, the arena takes the rest (09.12: at the usual split the fighters were 110 px tall and the event word
     *  sat on their faces; the editors had ~150 px of empty space under the code). */
    private fun fightArena() {
        val sp = vsplit ?: return
        val eds = listOfNotNull(editor, visitorEditor)
        if (eds.isEmpty() || sp.height <= 0) return
        val lines = eds.maxOf { it.document.lineCount } + 1
        val need = lines * eds.first().lineHeight + 110   // tab row, name plate, margins
        val h = sp.height - sp.dividerWidth
        sp.proportion = (1f - need.toFloat() / h).coerceIn(baseSplit, 0.66f)
    }

    /** The 6-s result gets a taller arena so the visitor's QR is drawn at 6 px per module (review r7 change 2). It stays tall
     *  on the ready screen while that QR is still up (corner card, then the plain QR), so the code stays big enough to scan;
     *  the choice and the fight go back to the usual split, where the code below matters. */
    private fun tallArena(on: Boolean) {
        val sp = vsplit ?: return
        if (!on) { sp.proportion = baseSplit; return }
        val h = sp.height - sp.dividerWidth; val w = arena.width.takeIf { it > 0 } ?: sp.width
        if (h <= 0 || w <= 0) return
        val need = ArenaPanel.resultHeight(w, maxOf(arena.qr?.width ?: 49, 49))   // sized for version 8 even when the code is smaller: the champion card keeps its 2-line sentence (08.12 run: a v7 QR gave a shorter arena)
        sp.proportion = (need.toFloat() / h).coerceIn(baseSplit, 0.75f)
    }

    /** Every visitor types a 3-letter tag after the fight, win or lose (review r7 change 4). The tag goes on both cards, the QR,
     *  the header, the challenger editor's title and the ticker; a winner's also on the title, in the code and on the editor tab. */
    private fun tagPlayer(o: Outcome, line: Int?) {
        crowning = true; nextButton.isEnabled = false
        val won = o.won
        val dlg = InitialsDialog(root, o.visitor, o.why, if (won) "YOU TOOK THE TITLE" else "TAKE YOUR CARD",
            if (won) "TYPE YOUR INITIALS · your name goes into the champion's code" else "TYPE YOUR INITIALS · they go on your card")
        val taken = takenNames()
        // test tags: plain first names, none of them a game character (review r5: "ZED" three times, and Zed is a League champion)
        if (System.getProperty("aor.autoplay") != null) javax.swing.Timer(1500) { dlg.typeForTest(FilmScript.current()?.tag ?: (TEST_TAGS.filter { it !in taken }.ifEmpty { listOf("AMY") }).random()) }.apply { isRepeats = false }.start()
        dlg.show()
        val tag = Tags.unique(Tags.clean(dlg.initials, o.visitor), taken)
        o.tag = tag
        arena.challJersey = tag
        challLine?.let { c -> arena.firedByB = arena.firedByB?.plus(c to tag) }   // the 2× replay names the visitor's line by the tag
        // one name on every surface: header, both cards, the QR and its caption, the challenger editor's title, the banner
        showOutcome(o)
        challTitle.text = challTitle.text.replace("visitor ${o.visitor}", tag)
        arena.renameInBanner("visitor ${o.visitor}", tag)
        if (won) {
            val oldName = champName
            var evict: Pair<String, String>? = null
            champName = tag
            nameFile.writeText(tag)
            history.appendText("${Instant.now()} visitor=${o.visitor} name=$tag crowned\n")
            challTab?.setText("$tag.js")   // the champion's file tab says the new name too (review r7: the tab stayed visitor-2.js)
            pendingCrown?.let { (old, new) ->
                val fallen = lineage.crown(old, new, line, tag, java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")))
                // the eviction beat (review r9 ADV-12-7): the tag this title replaced is struck, then the fan's types in
                val gone = Eviction.replaced(fallen, old, line)
                // no fan's line fell and none took a place (an inserted branch): nothing is out; the beat says the line went OVER
                evict = if (gone != null || Eviction.tookAPlace(old, new, line)) (gone?.tag ?: oldName) to Eviction.outLabel(gone, oldName)
                        else oldName to Eviction.overLabel(oldName)
                // the same title as a git commit by the fan: IntelliJ's Annotate and `git log bot.js` show the crowd's history
                val code = new.split("\n").getOrNull(line ?: -1)?.let(Lineage::key).orEmpty()
                ApplicationManager.getApplication().executeOnPooledThread {
                    // then IntelliJ's own Annotate gutter on the champion's code shows every fan's commit (ADV-TWIN-1)
                    if (BoothGit.commit(dir, "bot.js", tag, "$tag took the title (visitor ${o.visitor}): $code", STARTER)) {
                        editor?.let { BoothAnnotate.refresh(project, it, dir, champion) { ui { wallAfterResult(line) } } }
                        // the visitor's card names the commit (ADV-WOW-5): the QR on screen is redrawn with it
                        BoothGit.head(dir)?.let { h -> ui { o.commit = h; if (outcome === o && arena.qr != null) arena.qr = Qr.of(o.cardUrl()) } }
                    }
                }
            }
            pendingCrown = null
            showChampion(line, evict)
        } else {
            history.appendText("${Instant.now()} visitor=${o.visitor} name=$tag tagged\n")
            refreshTicker()
        }
        tallArena(true)
        resultUntil = maxOf(resultUntil, System.currentTimeMillis() + 6000)   // the split card with the tag and its QR: 6 s to scan
        crowning = false
        if (next == null || (next?.isDone == true && next?.getNow(null) != null)) { nextButton.isEnabled = true }
        listeners.forEach { it() }
    }
    /** WALL VIEW (film review r6: WOW ADV-WOW-1, 06 P0-2, 12 P0-2). After a title, once IntelliJ's Annotate is on, the arena
     *  tab gives the whole screen to the champion's bot.js at a big font for [WallView.HOLD_MS]: the Annotate gutter becomes a
     *  column of the fans' names, the new one in the middle. At the shipped split the gutter was ~6 px at 480p (gate test 19.12,
     *  video/gate_annotate_34_result.png). It waits until the result card has gone to its corner (the QR needs its 6 s to scan);
     *  A, B or Space ends it at once, and nothing else changes: same editor, same file, same gutter, only bigger. */
    private var wallOn = false
    private var wallSplit = 0f
    private var wallTimer: javax.swing.Timer? = null
    private fun wallAfterResult(line: Int?, waited: Int = 0) {
        if (System.getProperty("aor.wall") == "off" || wallOn) return
        val ready = !busy() && System.currentTimeMillis() >= resultUntil
        if (!ready) { if (waited < 80) javax.swing.Timer(250) { wallAfterResult(line, waited + 1) }.apply { isRepeats = false; start() }; return }
        wallView(line)
    }
    private fun wallView(line: Int?) {
        val ed = editor ?: return; val sp = vsplit ?: return
        if (ed.isDisposed || wallOn || choosing != null || fighting) return
        wallOn = true; wallSplit = sp.proportion
        arena.isVisible = false
        (sp.secondComponent as? JBSplitter)?.secondComponent?.isVisible = false
        ed.colorsScheme.editorFontSize = WallView.FONT
        sp.revalidate(); sp.repaint()
        showRail(ed, line)
        line?.let { l -> ui { if (!ed.isDisposed && wallOn) ed.scrollingModel.scrollTo(com.intellij.openapi.editor.LogicalPosition(l, 0), com.intellij.openapi.editor.ScrollType.CENTER) } }
        thisLogger().warn("AOR wall: on, line=${line?.plus(1)}, font=${WallView.FONT}")
        wallTimer?.stop()
        wallTimer = javax.swing.Timer(WallView.HOLD_MS) { endWall() }.apply { isRepeats = false; start() }
        listeners.forEach { it() }
    }
    private fun endWall() {
        if (!wallOn) return
        wallOn = false; wallTimer?.stop(); wallTimer = null
        clearRail()
        arena.isVisible = true
        (vsplit?.secondComponent as? JBSplitter)?.secondComponent?.isVisible = true
        vsplit?.let { it.proportion = wallSplit; it.revalidate(); it.repaint() }
        editor?.let { if (!it.isDisposed) fitFont(it, fitBase[it] ?: 22) }
        thisLogger().warn("AOR wall: off")
        listeners.forEach { it() }
    }
    /** NAME RAIL (film review r7: WOW 6d option A, 12 ADV-12-3). The "← ZOE" chip sits at the end of its line (71–78 % of a
     *  1920 frame) and IntelliJ draws the Annotate gutter in its own small font (7 px), so no crop showed "her name among theirs".
     *  In the wall view every code line starts with its author in the chip font: the starter's KAI dim, older fans grey, the new
     *  holder coral. The same data as Annotate (Lineage = the booth's git authors). The new holder's cell is empty for
     *  [WallView.stampMs] (1.0 s: film review r8 want the empty slot to read, with three squeaks over it; the film take sets 2.6 s), then the name lands in one frame: the slot fills, nothing is swapped. */
    private val railInlays = mutableListOf<com.intellij.openapi.editor.Inlay<*>>()
    private var railTimer: javax.swing.Timer? = null
    private fun showRail(ed: Editor, newLine: Int?) {
        clearRail()
        val doc = ed.document
        val authors = lineage.authors(doc.text)
        var stamp: Pair<com.intellij.openapi.editor.Inlay<*>, RailCell>? = null
        for (i in 0 until doc.lineCount) {
            val text = doc.charsSequence.subSequence(doc.getLineStartOffset(i), doc.getLineEndOffset(i)).toString()
            if (text.isBlank()) continue
            val a = authors[i]
            val cell = when {
                a != null && i == newLine -> RailCell(RailCell.Kind.NEW, "", a.tag)
                a != null -> RailCell(RailCell.Kind.FAN, a.tag)
                else -> RailCell(RailCell.Kind.STARTER, WallView.STARTER)
            }
            val inlay = ed.inlayModel.addInlineElement(doc.getLineStartOffset(i), false, cell) ?: continue
            railInlays += inlay
            if (cell.kind == RailCell.Kind.NEW) stamp = inlay to cell
        }
        stamp?.let { (inlay, cell) ->
            railTimer = javax.swing.Timer(WallView.stampMs) { if (!ed.isDisposed && inlay.isValid) { cell.text = cell.pending; inlay.repaint(); thisLogger().warn("AOR wall: stamp ${cell.text}") } }.apply { isRepeats = false; start() }
        }
    }
    private fun clearRail() {
        railTimer?.stop(); railTimer = null
        railInlays.forEach { if (it.isValid) Disposer.dispose(it) }; railInlays.clear()
    }

    val wallShowing get() = wallOn

    private var crowning = false
    private var resultGen = 0

    /** The champion's line on a defence: the one that landed its last blow, else (standoff, no blow) the one that ran most.
     *  0-based index and the line's text in the champion's file as it fought. */
    private fun championLine(r: FightResult, file: File): Pair<Int, String>? {
        val at = r.ticks.lastOrNull { t -> t.events.any { it.startsWith("0:hit") } }?.aLine
            ?: r.ticks.mapNotNull { it.aLine }.groupingBy { it.substringBefore(':') }.eachCount().maxByOrNull { it.value }?.key
        val n = at?.substringBefore(':')?.toIntOrNull()?.minus(1) ?: return null
        return file.readLines().getOrNull(n)?.let { n to it }
    }

    private class NameTag(val text: String, val bg: Color = Booth.CORAL) : com.intellij.openapi.editor.EditorCustomElementRenderer {
        override fun calcWidthInPixels(inlay: com.intellij.openapi.editor.Inlay<*>): Int =
            inlay.editor.contentComponent.getFontMetrics(font(inlay)).stringWidth(text) + 24
        // as big as the editor's own text, so the pill fits its line (review r4: the name poked above the pill at 13-px code)
        private fun font(inlay: com.intellij.openapi.editor.Inlay<*>) = Booth.mono(Font.BOLD, inlay.editor.colorsScheme.editorFontSize.toFloat())
        override fun paint(inlay: com.intellij.openapi.editor.Inlay<*>, g: java.awt.Graphics, r: java.awt.Rectangle, attrs: TextAttributes) {
            g.color = bg; g.fillRoundRect(r.x + 8, r.y + 2, r.width - 8, r.height - 4, 8, 8)
            g.color = Booth.STAGE; g.font = font(inlay)
            g.drawString(text, r.x + 16, r.y + (r.height + g.fontMetrics.ascent - g.fontMetrics.descent) / 2)
        }
    }

    /** Collapses the leading comment block into one "// …" line so the visitor sees the branches. */
    private fun foldHeader(ed: Editor, font: Int = 22, comments: Boolean = false) {
        val doc = ed.document
        var last = -1
        for (l in 0 until doc.lineCount) {
            val t = doc.getText(com.intellij.openapi.util.TextRange(doc.getLineStartOffset(l), doc.getLineEndOffset(l))).trim()
            if (t.startsWith("//")) last = l else break
        }
        if (last < 0) return
        ed.foldingModel.runBatchFoldingOperation {
            ed.foldingModel.allFoldRegions.forEach { ed.foldingModel.removeFoldRegion(it) }
            // one fold per header line, so the gutter runs 1, 2, 3 … and matches "fired: line N" (review r8: line 2 was skipped in every gutter)
            for (l in 0..last) ed.foldingModel.addFoldRegion(doc.getLineStartOffset(l), doc.getLineEndOffset(l), if (l == 0) "// bot header" else "//…")?.isExpanded = false
            // in the fight the sentence is already in the arena header: fold every trailing comment to //… so no line wraps (AD_R2 §2)
            if (comments) for (l in last + 1 until doc.lineCount) {
                val start = doc.getLineStartOffset(l); val text = doc.getText(com.intellij.openapi.util.TextRange(start, doc.getLineEndOffset(l)))
                val at = text.indexOf("//"); if (at > 0) ed.foldingModel.addFoldRegion(start + at, doc.getLineEndOffset(l), "//…")?.isExpanded = false
            }
        }
        fitFont(ed, font)
    }

    /** The champion's code grows by a line per title: shrink the font (base → 13) until every visual row fits the editor.
     *  Refits on resize (the IDE frame goes full screen after the layout is built; 08.12 run32: last lines cut off).
     *  One chain per editor: a newer call (new text, resize) stops the older one (08.12 run34: two chains fought, 30 → 23 → 29). */
    private val fitBase = java.util.WeakHashMap<Editor, Int>()
    private val fitGen = java.util.WeakHashMap<Editor, Int>()
    private fun fitFont(ed: Editor, size: Int = 22) {
        if (wallOn && ed === editor) { ed.colorsScheme.editorFontSize = WallView.FONT; return }   // the wall view holds its own size
        if (fitBase.put(ed, size) == null) ed.component.addComponentListener(object : java.awt.event.ComponentAdapter() {
            private var lastH = -1
            override fun componentResized(e: java.awt.event.ComponentEvent) {
                val h = ed.component.height; if (h == lastH || ed.isDisposed) return; lastH = h
                fitFont(ed, fitBase[ed] ?: 22)
            }
        })
        // the real IDE frame scales fonts and adds line spacing (line height ≈ 1.65 × font size, run34): keep booth editors at 1.0
        ed.colorsScheme.lineSpacing = 1.0f
        val gen = (fitGen[ed] ?: 0) + 1; fitGen[ed] = gen
        fitStep(ed, size, gen, 0)
    }

    private fun fitStep(ed: Editor, size: Int, gen: Int, waits: Int) {
        if (fitGen[ed] != gen) return
        ed.colorsScheme.editorFontSize = size
        ApplicationManager.getApplication().invokeLater {
            if (ed.isDisposed || fitGen[ed] != gen) return@invokeLater
            val rows = ed.offsetToVisualPosition(ed.document.textLength).line + 1
            val room = ed.scrollingModel.visibleArea.height
            // a freshly created editor has no size yet: wait for layout (up to ~2 s) instead of giving up
            if (room <= 0) { if (waits < 20) javax.swing.Timer(100) { fitStep(ed, size, gen, waits + 1) }.apply { isRepeats = false; start() }; return@invokeLater }
            if (rows * ed.lineHeight > room && size > 13) fitStep(ed, size - 1, gen, waits)
            else if (System.getProperty("aor.autoplay") != null) thisLogger().warn("AOR fit: size=$size rows=$rows lh=${ed.lineHeight} room=$room fits=${rows * ed.lineHeight <= room}")
        }
    }

    private fun writeChampion(text: String, then: () -> Unit = {}) = ApplicationManager.getApplication().invokeLater {
        val vf = LocalFileSystem.getInstance().refreshAndFindFileByIoFile(champion) ?: return@invokeLater
        val doc = FileDocumentManager.getInstance().getDocument(vf) ?: return@invokeLater
        WriteCommandAction.runWriteCommandAction(project, "New Champion", null, {
            doc.setText(text)
            FileDocumentManager.getInstance().saveDocument(doc)
        })
        editor?.let { foldHeader(it, comments = true) }
        then()
    }

    override fun dispose() {}

    companion object {
        const val STARTER = "// Arena bot. Called every tick, no memory between calls.\n" +
            "// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }\n" +
            "function move(me, enemy) {\n  return (\n    me.near ? 'attack' :\n    'forward'\n  );\n}\nmodule.exports = { move };\n"
        private val games = HashMap<Project, Game>()
        /** Autoplay tags: plain first names, none of them a game character. */
        private val TEST_TAGS = listOf("AMY", "BEN", "DOT", "EVE", "IVY", "LEO", "RAY", "SAM", "MAY", "DAN", "KIM", "TOM")
        fun of(project: Project) = games.getOrPut(project) { Game(project).also { Disposer.register(project, it) } }
    }
}

/** The ready screen's sub-line and when it changes (pure, so a test can drive it without an IDE). */
/** The champion's name plate over bot.js (live run 18.12: "♛ DAN · champion · 2 lines picked by 2 fans · defended ×2 · tired −16 hp"
 *  filled the 1920-px pane to the last pixel; a third title or a narrower screen cut it with "…"). Shorter forms drop the least
 *  useful part first: the word "champion" (the crown says it), then the tired hp, then the reign; the fans' credit stays. */
object ChampTitle {
    fun variants(name: String, credit: String, reign: String): List<String> {
        val c = if (credit.isNotEmpty()) " · $credit" else ""
        val short = reign.substringBefore(" · ")
        return listOf("♛ $name · champion$c · $reign", "♛ $name$c · $reign", "♛ $name$c · $short", "♛ $name$c", "♛ $name").distinct()
    }
    fun pick(variants: List<String>, room: Int, width: (String) -> Int): String = variants.firstOrNull { width(it) <= room } ?: variants.last()
}

object ReadyCopy {
    /** the lane (arena/lane.js) asks Junie only with a token; without one every pair comes from the tested reserve or the arena */
    fun junieOnline() = !System.getenv("JUNIE_TOKEN").isNullOrBlank()
    /** the ticker while the next pair is being prepared: never "Junie is writing" when Junie cannot run (live run 18.12, no token) */
    fun writing(online: Boolean) = if (online) "Junie is writing the next pair…" else "Junie is offline · picking the next pair from the tested reserve…"

    /** under GET READY, before the day's first pair */
    fun first(online: Boolean) = if (online) "Junie is writing the first pair…" else "picking the first pair from the tested reserve…"

    /** review r8 (B14): the game's name was never an action on screen. Say who wrote the two changes, then "accept one".
     *  playtest 12.12 (q1 right 60%): the verb leads; 18.12 (q2 "who wrote the changes" right 58%): name what Junie is.
     *  No pair yet: say Junie is still writing (r9: "PICK ONE" while A and B did nothing read as a promise). */
    fun sub(source: String?, online: Boolean = junieOnline()) = when (source) {
        "LIVE", "CACHED" -> "PRESS A OR B · AI AGENT JUNIE WROTE 2 CHANGES · ACCEPT ONE"
        null -> if (online) "JUNIE IS WRITING YOUR TWO CHANGES…" else "PICKING YOUR TWO TESTED CHANGES…"
        else -> "PRESS A OR B · ACCEPT ONE OF TWO TESTED CHANGES"
    }

    /** Brings the ready screen in line with the pair ([source] null: none yet). "GET READY" becomes the ready title once a
     *  pair exists; an up ready title only gets its new sub-line, no restart of its animation. False when no ready screen is up. */
    fun refresh(arena: ArenaPanel, beat: String, source: String?): Boolean = when (arena.bannerText) {
        "GET READY" -> { if (source != null) arena.setBanner(beat, sub(source), keys = true); source != null }
        beat -> { arena.setSub(sub(source)); true }
        else -> false
    }
}

class GameToolWindowFactory : ToolWindowFactory {
    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val game = Game.of(project)
        toolWindow.contentManager.addContent(ContentFactory.getInstance().createContent(game.root, null, false))
        game.start()
    }
}

/** The wall view's numbers: tag cap height ≥48 px in a 1080 master (film gate) needs a ~44-pt editor font on a 1920 frame. */
object WallView {
    const val FONT = 44
    const val HOLD_MS = 6000
    /** the new holder's rail cell stays empty this long, then her name lands in one frame */
    const val STAMP_MS = 1000
    /** The film take's empty hold: -Daor.wallStampMs (gradle -PaorWallStampMs), read once, 500..4000 ms. Film review r11 (12 P1-1):
     *  2600 lets the camera push (0.8 s) and settle (0.8 s) run over the really empty cell before its 1.0-s hold, with no frozen
     *  frame in the edit. Even at 4000 the filled name stays [HOLD_MS] − 4000 = 2.0 s before the wall ends. */
    val stampMs: Int = stampFrom(System.getProperty("aor.wallStampMs"))
    fun stampFrom(v: String?): Int = v?.trim()?.toIntOrNull()?.coerceIn(500, 4000) ?: STAMP_MS
    /** the starter bot's author in the booth's git (BoothGit.commit) */
    const val STARTER = "KAI"
}

/** One cell of the wall view's name rail: a fixed-width pill (3 letters wide) at the start of a code line, in the chip font. */
class RailCell(val kind: Kind, var text: String, val pending: String = text) : com.intellij.openapi.editor.EditorCustomElementRenderer {
    enum class Kind { STARTER, FAN, NEW }
    private fun font(inlay: com.intellij.openapi.editor.Inlay<*>) = Booth.mono(Font.BOLD, inlay.editor.colorsScheme.editorFontSize.toFloat())
    override fun calcWidthInPixels(inlay: com.intellij.openapi.editor.Inlay<*>): Int =
        inlay.editor.contentComponent.getFontMetrics(font(inlay)).stringWidth("MMM") + 40
    override fun paint(inlay: com.intellij.openapi.editor.Inlay<*>, g: java.awt.Graphics, r: java.awt.Rectangle, attrs: TextAttributes) {
        val (bg, fg) = when (kind) {
            Kind.STARTER -> Color(0x1E1F22) to Color(0x5A5F66)
            Kind.FAN -> Booth.DIM to Booth.STAGE
            Kind.NEW -> (if (text.isEmpty()) Color(0x2A2C31) else Booth.CORAL) to Booth.STAGE
        }
        (g as? java.awt.Graphics2D)?.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = bg; g.fillRoundRect(r.x + 4, r.y + 3, r.width - 24, r.height - 6, 10, 10)
        if (text.isEmpty()) return
        g.color = fg; g.font = font(inlay)
        val w = g.fontMetrics.stringWidth(text)
        g.drawString(text, r.x + 4 + (r.width - 24 - w) / 2, r.y + (r.height + g.fontMetrics.ascent - g.fontMetrics.descent) / 2)
    }
}
