package live.automateai.aor

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.WriteAction
import com.intellij.openapi.diagnostic.thisLogger
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.content.ContentFactory
import java.awt.BorderLayout
import java.awt.Font
import java.io.File
import java.time.Instant
import java.util.concurrent.CompletableFuture
import javax.swing.JButton
import javax.swing.JPanel
import javax.swing.JTextArea
import javax.swing.SwingUtilities

/**
 * King of the hill. The champion is <project>/bot.js. Each visitor:
 *   1. sees Junie's two one-line changes to the champion in the diff viewer and accepts one (10 s);
 *   2. watches that challenger fight the champion (up to 20 s);
 *   3. if the challenger wins, it becomes the new champion (bot.js is rewritten in the editor).
 * While a fight plays, Junie is already writing the pair for the next visitor against the new champion.
 */
class Game(private val project: Project) {
    private val dir = File(project.basePath!!)
    private val home = Engine.home(dir)
    private val champion = File(dir, "bot.js")
    private val work = File(dir, ".aor").apply { mkdirs() }
    private val history = File(work, "history.log")
    private var round = history.takeIf { it.exists() }?.readLines()?.count { it.isNotBlank() } ?: 0
    private var reign = 0
    private var next: CompletableFuture<Offer?>? = null
    private var lastFight = "No fight yet: the bot only walks forward."

    val arena = ArenaPanel()
    private val status = JBLabel().apply { font = font.deriveFont(Font.BOLD, 14f) }
    private val code = JTextArea(8, 60).apply { isEditable = false; font = Font(Font.MONOSPACED, Font.PLAIN, 13) }
    val nextButton = JButton("Next visitor").apply { isEnabled = false; addActionListener { playRound() } }
    val root = JPanel(BorderLayout()).apply {
        add(JPanel(BorderLayout()).apply { add(status, BorderLayout.CENTER); add(nextButton, BorderLayout.EAST) }, BorderLayout.NORTH)
        add(arena, BorderLayout.CENTER)
        add(JBScrollPane(code), BorderLayout.SOUTH)
    }

    /** Called once the tool window is shown. */
    fun start() {
        if (!champion.exists()) champion.writeText(STARTER)
        showChampion()
        prepareNext()
    }

    private fun showChampion() {
        code.text = "// Champion after $round visitors, held the title for $reign fights\n" + champion.readText()
    }

    private fun prepareNext() {
        nextButton.isEnabled = false
        status.text = "Junie is writing two changes for the next visitor…"
        val out = File(work, "next")
        val champCopy = File(work, "champion_for_next.js").also { champion.copyTo(it, overwrite = true) }
        next = CompletableFuture.supplyAsync {
            runCatching { Engine.preparePair(home, champCopy, lastFight, out) }.onFailure { thisLogger().warn("AOR lane failed", it) }.getOrNull()
        }.whenComplete { offer, _ ->
            SwingUtilities.invokeLater {
                if (offer == null) { status.text = "Junie had no pair this time. Press Next visitor to ask again."; nextButton.isEnabled = true; next = null }
                else if (!fighting) { status.text = "Ready: Junie wrote two changes (${offer.source}, ${"%.0f".format(offer.secs)} s)."; nextButton.isEnabled = true }
                listeners.forEach { it() }
            }
        }
    }

    private var fighting = false
    val listeners = mutableListOf<() -> Unit>()

    fun playRound() {
        val offer = next?.getNow(null)
        if (offer == null) { prepareNext(); return }
        nextButton.isEnabled = false
        val dlg = RoundDialog(project, offer, Engine.changedLine(champion, offer.a), Engine.changedLine(champion, offer.b))
        val shown = System.currentTimeMillis()
        dlg.show()
        val decideMs = System.currentTimeMillis() - shown
        val picked = if (dlg.choice == 2) offer.b else offer.a
        val letter = if (dlg.choice == 2) "B" else "A"
        round++
        // keep the challenger file: the offer folder is overwritten by the next preparation
        val challenger = File(work, "challenger.js").also { picked.copyTo(it, overwrite = true) }
        val oldChampion = File(work, "champion_in_fight.js").also { champion.copyTo(it, overwrite = true) }
        fighting = true
        status.text = "Visitor $round accepted change $letter${if (dlg.timedOut) " (time ran out, picked at random)" else ""}. Fight!"
        CompletableFuture.supplyAsync { Engine.fight(home, oldChampion, challenger, round) }.whenComplete { r, err ->
            SwingUtilities.invokeLater {
                if (r == null) { fighting = false; status.text = "The arena failed: ${err?.message}"; nextButton.isEnabled = true; return@invokeLater }
                lastFight = Engine.describe(r)
                if (r.challengerWon) { writeChampion(challenger.readText()); reign = 0 } else reign++
                history.appendText("${Instant.now()} visitor=$round pick=$letter timed_out=${dlg.timedOut} decide_ms=$decideMs source=${offer.source} " +
                    "winner=${r.winner} reason=${r.reason} hp=${r.champHp}/${r.challHp} ticks=${r.ticks.size}\n")
                prepareNext() // Junie starts on the next pair while this fight plays
                arena.play(r, "CHAMPION", "VISITOR $round (change $letter)") {
                    fighting = false
                    arena.setBanner(if (r.challengerWon) "NEW CHAMPION: visitor $round" else "TITLE DEFENDED")
                    showChampion()
                    if (next?.isDone == true) { status.text = "Ready for the next visitor."; nextButton.isEnabled = true }
                    listeners.forEach { it() }
                }
            }
        }
    }

    private fun writeChampion(text: String) {
        ApplicationManager.getApplication().invokeAndWait {
            WriteAction.run<RuntimeException> {
                val vf = LocalFileSystem.getInstance().refreshAndFindFileByIoFile(champion)
                if (vf != null) vf.setBinaryContent(text.toByteArray()) else champion.writeText(text)
            }
        }
    }

    companion object {
        const val STARTER = "// Arena bot. Called every tick, no memory between calls.\n" +
            "// me / enemy: { hp, x, near, cooldown, dodgeCooldown, distance }\n" +
            "// Return one of: 'forward' | 'retreat' | 'attack' | 'dodge' | 'shield'\n" +
            "function move(me, enemy) {\n  return 'forward';\n}\nmodule.exports = { move };\n"
        private val games = HashMap<Project, Game>()
        fun of(project: Project) = games.getOrPut(project) { Game(project) }
    }
}

class GameToolWindowFactory : ToolWindowFactory {
    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val game = Game.of(project)
        toolWindow.contentManager.addContent(ContentFactory.getInstance().createContent(game.root, null, false))
        game.start()
    }
}
