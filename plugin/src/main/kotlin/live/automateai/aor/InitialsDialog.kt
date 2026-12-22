package live.automateai.aor

import com.intellij.openapi.ui.DialogWrapper
import java.awt.Dimension
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.KeyboardFocusManager
import java.awt.KeyEventDispatcher
import java.awt.RenderingHints
import java.awt.event.KeyEvent
import javax.swing.Action
import javax.swing.JComponent
import javax.swing.Timer

/**
 * Arcade-style initials for every visitor after the fight (review r7 change 4: not only the new champion): three letters,
 * typed on the booth keyboard, 12 s. Enter or the third letter confirms; time out keeps "V<n>" (visitor number).
 * The tag goes on the visitor's card and QR; a winner's also on the title and in the code.
 */
class InitialsDialog(parent: java.awt.Component, private val visitor: Int, private val why: String,
                     private val headline: String = "YOU TOOK THE TITLE",
                     private val prompt: String = "TYPE YOUR INITIALS · your name goes into the champion's code") : DialogWrapper(parent, false) {
    var initials = ""; private set
    private var left = 120
    private val pane = Pane()
    private val tick = Timer(100) { left--; pane.repaint(); if (left <= 0) finish() }
    private val keys = KeyEventDispatcher { e ->
        if (e.id != KeyEvent.KEY_PRESSED) return@KeyEventDispatcher false
        when {
            e.keyCode == KeyEvent.VK_ENTER && initials.isNotEmpty() -> finish()
            e.keyCode == KeyEvent.VK_BACK_SPACE -> initials = initials.dropLast(1)
            e.keyCode in KeyEvent.VK_A..KeyEvent.VK_Z && initials.length < 3 -> { initials += e.keyCode.toChar(); if (initials.length == 3) Timer(600) { finish() }.apply { isRepeats = false }.start() }
        }
        pane.repaint(); true
    }

    init {
        isModal = true
        setUndecorated(true)
        init()
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(keys)
        showing = true
        tick.start()
    }

    /** For dev autoplay and tests: type the letters as a visitor would. */
    fun typeForTest(text: String) {
        text.uppercase().filter { it in 'A'..'Z' }.take(3).forEach { initials += it }; pane.repaint()
        Timer(900) { finish() }.apply { isRepeats = false }.start()
    }

    private fun finish() { if (!isDisposed) { if (initials.isEmpty()) initials = "V$visitor"; close(OK_EXIT_CODE) } }

    private inner class Pane : JComponent() {
        init { preferredSize = Dimension(1100, 520) }
        override fun paintComponent(g0: Graphics) {
            val g = g0 as Graphics2D
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g.color = Booth.STAGE; g.fillRect(0, 0, width, height)
            fun center(t: String, y: Int) = g.drawString(t, width / 2 - g.fontMetrics.stringWidth(t) / 2, y)
            g.font = Booth.mono(Font.BOLD, 72f); g.color = Booth.CORAL; center(headline, 110)
            g.font = Booth.mono(Font.BOLD, 26f); g.color = Booth.MUTED; center("\"$why\"", 160)
            g.font = Booth.mono(Font.BOLD, 30f); g.color = Booth.TEXT; center(prompt, 230)
            val box = 140; val gap = 30; val x0 = width / 2 - (3 * box + 2 * gap) / 2
            for (k in 0 until 3) {
                val x = x0 + k * (box + gap)
                g.color = Booth.ISLAND; g.fillRoundRect(x, 270, box, 170, 18, 18)
                g.color = if (k == initials.length && (left / 4) % 2 == 0) Booth.CORAL else Booth.ISLAND2
                g.fillRect(x + 20, 420, box - 40, 8)
                initials.getOrNull(k)?.let { c ->
                    g.font = Booth.mono(Font.BOLD, 120f); g.color = Booth.GOLD
                    g.drawString("$c", x + box / 2 - g.fontMetrics.stringWidth("$c") / 2, 400)
                }
            }
            g.font = Booth.mono(Font.BOLD, 24f); g.color = Booth.DIM; center("${(left + 9) / 10} s · ENTER to confirm", 495)
        }
    }

    override fun createCenterPanel(): JComponent = pane
    override fun createActions(): Array<Action> = emptyArray()
    override fun dispose() {
        tick.stop(); showing = false
        KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(keys)
        super.dispose()
    }

    companion object {
        /** The booth input lock lets letters, Enter and Backspace through while a champion types initials. */
        @Volatile var showing = false
    }
}

/** Tags on a public screen: three letters that read as a slur or an obscenity become the visitor number instead. */
object Tags {
    private val BLOCKED = setOf("ASS", "CUM", "DIK", "DIC", "FAG", "FCK", "FUC", "FUK", "FKU", "JIZ", "KKK", "KYS", "NAZ", "NGR", "NIG",
        "PUS", "SEX", "SHT", "SUK", "TIT", "VAG", "WTF", "XXX", "HOE", "COK", "CUK", "POO", "FAP")
    fun clean(initials: String, visitor: Int): String {
        if (initials == "V$visitor") return initials   // the timeout fallback: the visitor number itself, digits included
        // the one gate before the TV, the card and history.log (name=\S+): only A-Z, at most three (08.12 bench: "A B" split
        // the journal's name, Cyrillic and emoji went through as typed)
        val t = initials.uppercase().filter { it in 'A'..'Z' }.take(3)
        return if (t.isEmpty() || t in BLOCKED) "V$visitor" else t
    }

    /** Two visitors who type the same initials get ZED and ZED2, so the ticker and the QR never mix them up (review r5). */
    fun unique(initials: String, taken: Set<String>): String =
        if (initials !in taken) initials else generateSequence(2) { it + 1 }.map { "$initials$it" }.first { it !in taken }   // 08.12 bench: (2..99) threw on the 100th AMY and left the booth stuck in the tag screen
}
