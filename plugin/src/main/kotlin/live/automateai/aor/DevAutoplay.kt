package live.automateai.aor

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.diagnostic.thisLogger
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.ProjectActivity
import java.awt.Window
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import javax.swing.AbstractButton
import javax.swing.SwingUtilities

/**
 * With -Daor.open=true (gradle runIde sets it) the game opens when the project does. The rest is development only: with -Daor.autoplay=N the game window opens by itself and plays N rounds with no one at the keyboard:
 * a "visitor" clicks Accept A or B after 3 s. With -Daor.shots=<dir> it saves a picture of every window at each step,
 * painted by the IDE itself (so other windows on the screen never get in the way). Does nothing at a real booth.
 */
class DevAutoplay : ProjectActivity {
    override suspend fun execute(project: Project) {
        val locked = System.getProperty("aor.kiosk") == "true"
        val rounds = System.getProperty("aor.autoplay")?.toIntOrNull()
        if (rounds == null) {
            if (System.getProperty("aor.open") == "true") ApplicationManager.getApplication().invokeLater { Kiosk.open(project, locked) }
            return
        }
        // 20.12 take1: launched without JUNIE_TOKEN, every pair came from the cache ("missing file") and the film needs LIVE ones
        if (FilmScript.on && !ReadyCopy.junieOnline()) {
            thisLogger().error("AOR film: JUNIE_TOKEN is not set, so no LIVE pairs; refusing the film take (export JUNIE_TOKEN first)")
            return
        }
        val shots = System.getProperty("aor.shots")?.let { File(it).apply { mkdirs() } }
        ApplicationManager.getApplication().invokeLater {
            Kiosk.open(project, locked)
        }
        // -Daor.record=<dir>: the IDE paints its own top window into numbered JPEGs at 10 fps, or every -Daor.recordMs ms (ffmpeg makes the video).
        // -Daor.recordScale=2 paints the same window at 2x (a 1920x1080 frame gives 3840x2160): text and Java2D are vector, so the film's
        // crops (the wall view rail, the crown arc) stay sharp on a 1080p screen.
        System.getProperty("aor.record")?.let { dir ->
            val out = File(dir).apply { mkdirs() }
            // the EDT only paints; JPEG encoding (slow at 2x: 10 fps when it ran on the EDT) goes to 3 workers, at most 6 frames queued
            val enc = java.util.concurrent.ThreadPoolExecutor(3, 3, 0L, java.util.concurrent.TimeUnit.MILLISECONDS,
                java.util.concurrent.ArrayBlockingQueue(6), java.util.concurrent.ThreadPoolExecutor.CallerRunsPolicy())
            val times = File(out, "frames.txt")   // frame number and paint time in ms, so the cut knows the real frame rate
            Thread {
                var n = 0
                while (true) {
                    val t0 = System.currentTimeMillis()
                    var img: BufferedImage? = null
                    runCatching { SwingUtilities.invokeAndWait { img = paint("jpg", recordScale) } }
                    img?.let { im -> val f = File(out, "f%05d.jpg".format(n)); times.appendText("$n $t0\n"); n++
                        enc.execute { runCatching { ImageIO.write(im, "jpg", f) } } }
                    Thread.sleep(maxOf(1L, (System.getProperty("aor.recordMs")?.toLongOrNull() ?: 100L) - (System.currentTimeMillis() - t0)))   // -PaorRecordMs=33 for smooth video
                }
            }.apply { isDaemon = true }.start()
        }
        // -Daor.monkey=<minutes>: random clicks, wheel, drags and key chords (Cmd+W, Cmd+Q, Cmd+, Double Shift…) posted to the real
        // event queue while the booth plays; then: arena tab still open, no extra windows, rounds still counted (AD_R2 §7 "the lock fails")
        System.getProperty("aor.monkey")?.toDoubleOrNull()?.let { minutes -> Thread {
            waitForGame(project); Thread.sleep(5000)
            val rnd = java.util.Random(7); val end = System.currentTimeMillis() + (minutes * 60_000).toLong()
            var events = 0; var maxWindows = 0
            val last = java.util.ArrayDeque<String>()
            // IntelliJ wraps every DialogWrapper in the same peer class "MyDialog", so name the wrapper itself: InitialsDialog is
            // the booth's own tag screen, anything else is a stray IDE dialog (08.12: an untitled MyDialog hid behind the tag-screen exception)
            fun winName(w: Window): String = w.javaClass.simpleName +
                ((w as? com.intellij.openapi.ui.DialogWrapperDialog)?.dialogWrapper?.let { "(" + it.javaClass.name.substringAfterLast('.') + ")" } ?: "") +
                ((w as? java.awt.Frame)?.title?.let { ":$it" } ?: (w as? java.awt.Dialog)?.title?.let { ":$it" } ?: "")
            fun note(e: String) { last.addLast(e); if (last.size > 6) last.removeFirst() }
            val staff = java.awt.event.InputEvent.CTRL_DOWN_MASK or java.awt.event.InputEvent.ALT_DOWN_MASK or java.awt.event.InputEvent.SHIFT_DOWN_MASK
            val mods = intArrayOf(0, java.awt.event.InputEvent.META_DOWN_MASK, java.awt.event.InputEvent.SHIFT_DOWN_MASK, java.awt.event.InputEvent.CTRL_DOWN_MASK, java.awt.event.InputEvent.ALT_DOWN_MASK,
                java.awt.event.InputEvent.META_DOWN_MASK or java.awt.event.InputEvent.SHIFT_DOWN_MASK)
            val keys = intArrayOf(java.awt.event.KeyEvent.VK_W, java.awt.event.KeyEvent.VK_Q, java.awt.event.KeyEvent.VK_COMMA, java.awt.event.KeyEvent.VK_SHIFT, java.awt.event.KeyEvent.VK_ESCAPE,
                java.awt.event.KeyEvent.VK_TAB, java.awt.event.KeyEvent.VK_ENTER, java.awt.event.KeyEvent.VK_F12, java.awt.event.KeyEvent.VK_E, java.awt.event.KeyEvent.VK_O, java.awt.event.KeyEvent.VK_N,
                java.awt.event.KeyEvent.VK_1, java.awt.event.KeyEvent.VK_DELETE, java.awt.event.KeyEvent.VK_Z, java.awt.event.KeyEvent.VK_X, java.awt.event.KeyEvent.VK_A, java.awt.event.KeyEvent.VK_B)
            while (System.currentTimeMillis() < end) {
                SwingUtilities.invokeAndWait {
                    val frame = com.intellij.openapi.wm.WindowManager.getInstance().getFrame(project) ?: return@invokeAndWait
                    val q = java.awt.Toolkit.getDefaultToolkit().systemEventQueue; val t = System.currentTimeMillis()
                    val x = rnd.nextInt(frame.width); val y = rnd.nextInt(frame.height)
                    val c = SwingUtilities.getDeepestComponentAt(frame, x, y) ?: frame; val p = SwingUtilities.convertPoint(frame, x, y, c)
                    val kind = rnd.nextInt(5)
                    note("k=$kind at ($x,$y) ${c.javaClass.simpleName} initials=${InitialsDialog.showing}")
                    when (kind) {
                        0, 1 -> { val btn = if (rnd.nextInt(4) == 0) java.awt.event.MouseEvent.BUTTON3 else java.awt.event.MouseEvent.BUTTON1
                            val n = 1 + rnd.nextInt(2)
                            for (id in listOf(java.awt.event.MouseEvent.MOUSE_PRESSED, java.awt.event.MouseEvent.MOUSE_RELEASED, java.awt.event.MouseEvent.MOUSE_CLICKED))
                                q.postEvent(java.awt.event.MouseEvent(c, id, t, if (btn == java.awt.event.MouseEvent.BUTTON3) java.awt.event.InputEvent.BUTTON3_DOWN_MASK else java.awt.event.InputEvent.BUTTON1_DOWN_MASK, p.x, p.y, n, btn == java.awt.event.MouseEvent.BUTTON3, btn)) }
                        2 -> q.postEvent(java.awt.event.MouseWheelEvent(c, java.awt.event.MouseEvent.MOUSE_WHEEL, t, 0, p.x, p.y, 0, false, java.awt.event.MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, if (rnd.nextBoolean()) 1 else -1))
                        3 -> { q.postEvent(java.awt.event.MouseEvent(c, java.awt.event.MouseEvent.MOUSE_PRESSED, t, java.awt.event.InputEvent.BUTTON1_DOWN_MASK, p.x, p.y, 1, false, 1))
                            q.postEvent(java.awt.event.MouseEvent(c, java.awt.event.MouseEvent.MOUSE_DRAGGED, t, java.awt.event.InputEvent.BUTTON1_DOWN_MASK, p.x + 200, p.y + 40, 1, false, 1))
                            q.postEvent(java.awt.event.MouseEvent(c, java.awt.event.MouseEvent.MOUSE_RELEASED, t, 0, p.x + 200, p.y + 40, 1, false, 1)) }
                        else -> { var m = mods[rnd.nextInt(mods.size)]; if ((m and staff) == staff) m = 0
                            val k = keys[rnd.nextInt(keys.size)]
                            note("   key ${java.awt.event.KeyEvent.getKeyText(k)} mods=${java.awt.event.InputEvent.getModifiersExText(m)}")
                            val f = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().focusOwner ?: frame
                            q.postEvent(java.awt.event.KeyEvent(f, java.awt.event.KeyEvent.KEY_PRESSED, t, m, k, java.awt.event.KeyEvent.CHAR_UNDEFINED))
                            q.postEvent(java.awt.event.KeyEvent(f, java.awt.event.KeyEvent.KEY_RELEASED, t, m, k, java.awt.event.KeyEvent.CHAR_UNDEFINED)) }
                    }
                    events++
                    val nowW = Window.getWindows().filter { it.isShowing && it.width > 100 && it.height > 100 && it != frame }
                    if (nowW.size > maxWindows) thisLogger().warn("AOR monkey: new window ${nowW.map { w -> winName(w) }} after ${last.joinToString(" | ")}")
                    maxWindows = maxOf(maxWindows, nowW.size)
                }
                Thread.sleep(40)
            }
            Thread.sleep(3000)
            val open = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project).openFiles.map { it.name }
            val extra = Window.getWindows().filter { it.isShowing && it.width > 100 && it.height > 100 && it != com.intellij.openapi.wm.WindowManager.getInstance().getFrame(project) }.map { w -> winName(w) }
            val rounds = File(project.basePath, ".aor/history.log").takeIf { it.exists() }?.readLines()?.count { it.contains(" winner=") } ?: 0
            thisLogger().warn("AOR monkey: minutes=$minutes events=$events open=$open extraWindowsNow=$extra maxExtraWindowsSeen=$maxWindows rounds=$rounds fullscreen=${(com.intellij.openapi.wm.WindowManager.getInstance().getIdeFrame(project) as? com.intellij.openapi.wm.ex.IdeFrameEx)?.isInFullScreen}")
        }.start() }
        // -Daor.locktest=true: the input lock (review r2 #3) against synthetic clicks and keys posted to the real event queue, no real mouse
        if (System.getProperty("aor.locktest") == "true") Thread {
            waitForGame(project); Thread.sleep(4000)
            fun windows() = Window.getWindows().count { it.isShowing }
            val before = windows()
            Window.getWindows().filter { it.isShowing }.forEach { w -> thisLogger().warn("AOR locktest: before ${w.javaClass.simpleName} ${w.width}x${w.height}") }
            SwingUtilities.invokeAndWait {
                val frame = com.intellij.openapi.wm.WindowManager.getInstance().getFrame(project) ?: return@invokeAndWait
                val q = java.awt.Toolkit.getDefaultToolkit().systemEventQueue
                val t = System.currentTimeMillis()
                // clicks at the project widget, the version-control widget, the tab close cross and the settings gear
                for ((x, y) in listOf(110 to 15, 220 to 15, 176 to 46, 1278 to 15).map { (x, y) -> x * frame.width / 1400 to y * frame.height / 787 }) {
                    val c = SwingUtilities.getDeepestComponentAt(frame, x, y) ?: frame
                    thisLogger().warn("AOR locktest: click ($x,$y) of ${frame.width}x${frame.height} -> ${c.javaClass.name} ${(c as? javax.swing.JComponent)?.toolTipText ?: ""}")
                    val p = SwingUtilities.convertPoint(frame, x, y, c)
                    for (id in listOf(java.awt.event.MouseEvent.MOUSE_PRESSED, java.awt.event.MouseEvent.MOUSE_RELEASED, java.awt.event.MouseEvent.MOUSE_CLICKED))
                        q.postEvent(java.awt.event.MouseEvent(c, id, t, java.awt.event.InputEvent.BUTTON1_DOWN_MASK, p.x, p.y, 1, false, java.awt.event.MouseEvent.BUTTON1))
                }
                // Double Shift (Search Everywhere) and Cmd+, (Settings)
                val f = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().focusOwner ?: frame
                for (i in 0 until 2) {
                    q.postEvent(java.awt.event.KeyEvent(f, java.awt.event.KeyEvent.KEY_PRESSED, t, java.awt.event.InputEvent.SHIFT_DOWN_MASK, java.awt.event.KeyEvent.VK_SHIFT, java.awt.event.KeyEvent.CHAR_UNDEFINED))
                    q.postEvent(java.awt.event.KeyEvent(f, java.awt.event.KeyEvent.KEY_RELEASED, t, 0, java.awt.event.KeyEvent.VK_SHIFT, java.awt.event.KeyEvent.CHAR_UNDEFINED))
                }
                for (i in 0 until 2) {   // double Ctrl (Run Anything)
                    q.postEvent(java.awt.event.KeyEvent(f, java.awt.event.KeyEvent.KEY_PRESSED, t, java.awt.event.InputEvent.CTRL_DOWN_MASK, java.awt.event.KeyEvent.VK_CONTROL, java.awt.event.KeyEvent.CHAR_UNDEFINED))
                    q.postEvent(java.awt.event.KeyEvent(f, java.awt.event.KeyEvent.KEY_RELEASED, t, 0, java.awt.event.KeyEvent.VK_CONTROL, java.awt.event.KeyEvent.CHAR_UNDEFINED))
                }
                q.postEvent(java.awt.event.KeyEvent(f, java.awt.event.KeyEvent.KEY_PRESSED, t, java.awt.event.InputEvent.META_DOWN_MASK, java.awt.event.KeyEvent.VK_COMMA, ','))
            }
            // a real balloon, as an IDE update offer or a plugin tip would raise
            com.intellij.notification.Notification("System Messages", "Update available", "IntelliJ IDEA 2026.3 is ready to install", com.intellij.notification.NotificationType.INFORMATION).notify(project)
            Thread.sleep(3000)
            val open = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project).openFiles.map { it.name }
            fun texts(c: java.awt.Container): List<String> = c.components.flatMap { ch -> listOfNotNull((ch as? javax.swing.JLabel)?.text, (ch as? AbstractButton)?.text) + (if (ch is java.awt.Container) texts(ch) else emptyList()) }
            Window.getWindows().filter { it.isShowing }.forEach { w -> thisLogger().warn("AOR locktest: window ${w.javaClass.simpleName} ${w.width}x${w.height} texts=${texts(w).filter { it.isNotBlank() }.take(8)}") }
            // booth keys must still get through: wait for a pair, Space starts the round, A picks
            val game = Game.of(project)
            for (i in 0 until 60) { if (game.nextButton.isEnabled) break; Thread.sleep(1000) }
            fun key(code: Int) = SwingUtilities.invokeAndWait {
                val f = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().focusOwner ?: com.intellij.openapi.wm.WindowManager.getInstance().getFrame(project)!!
                java.awt.Toolkit.getDefaultToolkit().systemEventQueue.postEvent(java.awt.event.KeyEvent(f, java.awt.event.KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, code, java.awt.event.KeyEvent.CHAR_UNDEFINED))
            }
            val ready = game.nextButton.isEnabled
            key(java.awt.event.KeyEvent.VK_SPACE); Thread.sleep(3000)   // past the 2-s habit tape
            val choiceShown = game.arena.choice != null
            key(java.awt.event.KeyEvent.VK_A); Thread.sleep(1500)
            thisLogger().warn("AOR locktest: keys ready=$ready space->choice=$choiceShown A->picked=${game.arena.choice == null || game.arena.choice?.picked == 1}")
            // staff chord: the booth must close and give the IDE back (tabs, tool windows, full screen off)
            if (System.getProperty("aor.exittest") == "true") {
                SwingUtilities.invokeAndWait {
                    val f = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().focusOwner ?: com.intellij.openapi.wm.WindowManager.getInstance().getFrame(project)!!
                    java.awt.Toolkit.getDefaultToolkit().systemEventQueue.postEvent(java.awt.event.KeyEvent(f, java.awt.event.KeyEvent.KEY_PRESSED, System.currentTimeMillis(),
                        java.awt.event.InputEvent.CTRL_DOWN_MASK or java.awt.event.InputEvent.ALT_DOWN_MASK or java.awt.event.InputEvent.SHIFT_DOWN_MASK, java.awt.event.KeyEvent.VK_Q, java.awt.event.KeyEvent.CHAR_UNDEFINED))
                }
                Thread.sleep(3000)
                val fr = com.intellij.openapi.wm.WindowManager.getInstance().getIdeFrame(project) as? com.intellij.openapi.wm.ex.IdeFrameEx
                val twm = com.intellij.openapi.wm.ToolWindowManager.getInstance(project)
                thisLogger().warn("AOR exittest: open=${com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project).openFiles.map { it.name }} fullscreen=${fr?.isInFullScreen} visibleToolWindows=${twm.toolWindowIds.filter { twm.getToolWindow(it)?.isVisible == true }}")
            }
            thisLogger().warn("AOR locktest: windows before=$before after=${windows()} popups=${Window.getWindows().filter { it.isShowing && it != com.intellij.openapi.wm.WindowManager.getInstance().getFrame(project) }.map { it.javaClass.simpleName + ":" + it.name }} open=$open")
        }.start()
        Thread {
            val game = waitForGame(project)
            var played = 0; var step = 0
            var filmPicked = ""   // the film pick's tag + sentence, written by the pick thread, read after the round
            fun shot(tag: String) = shots?.let { d -> SwingUtilities.invokeAndWait { snap(File(d, "%02d_%s.png".format(step++, tag))) } }
            while (played < rounds) {
                while (!game.readyForNext) Thread.sleep(500)
                while (game.arena.replaying) Thread.sleep(200)
                Thread.sleep(1200)   // past the 0.3-s shrink of the champion card into the corner
                shot("ready")
                FilmScript.round = played
                var pick = if (Math.random() < 0.5) "Accept A" else "Accept B"
                val offerBefore = game.lastOffer
                Thread {
                    Thread.sleep(1000); shot("tape")   // READ THE CHAMP: the 2-s habit tape plays before the clock
                    Thread.sleep(2500)
                    shot("offer")
                    // film script: wait for this round's offer (the tape can run past 3.5 s), then pick by its test fights
                    FilmScript.current()?.let { v ->
                        var w = 0
                        while (w < 20_000 && (game.lastOffer == null || game.lastOffer === offerBefore)) { Thread.sleep(100); w += 100 }
                        Thread.sleep(2500)   // a visitor's few seconds of reading, so the take shows the offer
                        var keepNote = ""
                        game.lastOffer?.let { o ->
                            // KEEP:ZOE: which option keeps her line through the title, by the game's own title steps on the real files
                            var ka = true; var kb = true
                            v.keep?.let { fan ->
                                val champ = game.championCode(); val keys = game.linesBy(fan, champ).values.toSet()
                                ka = FilmScript.keeps(keys, champ, o.a.readText()); kb = FilmScript.keeps(keys, champ, o.b.readText())
                                keepNote = " keep:$fan lines=${keys.size} A=${if (ka) "keeps" else "evicts"} B=${if (kb) "keeps" else "evicts"}"
                            }
                            val k = FilmScript.choose(v, o.winA, o.winB, o.tagA, o.tagB, ka, kb)
                            if (k == null) {
                                thisLogger().warn("AOR film: RETAKE round $played ${v.tag}: no offered option keeps ${v.keep}'s line ($keepNote)")
                                ApplicationManager.getApplication().invokeLater { ApplicationManager.getApplication().exit(true, true, false) }
                                return@Thread
                            }
                            pick = if (k == 1) "Accept A" else "Accept B"
                            filmPicked = listOfNotNull(if (k == 1) o.tagA else o.tagB, if (k == 1) o.whyA else o.whyB).joinToString(" | ")
                        }
                        thisLogger().warn("AOR film: round $played ${v.tag}${if (v.win) "+" else "-"}${v.word ?: ""}${v.keep?.let { "/KEEP:$it" } ?: ""}${v.fire?.let { "/FIRE:$it" } ?: ""} wa=${game.lastOffer?.winA} wb=${game.lastOffer?.winB}$keepNote -> $pick [$filmPicked]")
                    }
                    ApplicationManager.getApplication().invokeLater { game.pick(if (pick == "Accept A") 1 else 2) }
                }.start()
                val roundStart = System.currentTimeMillis()
                ApplicationManager.getApplication().invokeLater { game.playRound() }   // IDE queue: write-safe, like a key press
                Thread.sleep(8000); shot("fight")
                // the 6-s result: the champion card (after the initials dialog, if the visitor took the title)
                var waited = 0
                while (waited < 60_000 && !(game.arena.cardOnResult && !InitialsDialog.showing)) { Thread.sleep(50); waited += 50 }
                if (waited < 60_000) {
                    // a new title's eviction beat (1.2 s): shoot the struck "OUT · …" and the typing, timed from its real start.
                    // Watched from the card on, not after a fixed 800 ms + dialog: r10 run, the 2nd beat began inside that wait and
                    // both shots (18, 19) came after it ended. The initials dialog opens just after the card (08.12), so the
                    // watch ends 1.5 s after the dialog is gone with no beat (a defence has none).
                    var ew = 0; var quiet = 0
                    while (ew < 15_000 && game.evictAt <= roundStart) {
                        if (ew >= 800 && !InitialsDialog.showing) quiet += 20 else quiet = 0
                        if (quiet >= 1500) break
                        Thread.sleep(20); ew += 20
                    }
                    val ev = game.evictAt
                    if (ev > roundStart) {
                        val late = System.currentTimeMillis() - ev
                        if (late > 400) thisLogger().warn("AOR autoplay: evict shot late by ${late - 400} ms")
                        Thread.sleep(maxOf(0L, ev + 400 - System.currentTimeMillis())); shot("evict")
                        Thread.sleep(maxOf(0L, ev + 850 - System.currentTimeMillis())); shot("typing")
                        // the big banner's hold (Eviction.HOLD_MS): both names on screen together
                        Thread.sleep(maxOf(0L, ev + Eviction.TOTAL_MS + 1200 - System.currentTimeMillis())); shot("evicthold")
                    }
                    while (InitialsDialog.showing) Thread.sleep(20)
                    Thread.sleep(900); shot("result")
                    // ADV-WOW-7: the 2× replay of the last 4 s starts when the card moves to the corner
                    var rw = 0
                    while (rw < 20_000 && !game.arena.replaying) { Thread.sleep(100); rw += 100 }
                    if (game.arena.replaying) { Thread.sleep(1500); shot("replay") }
                    // the wall view after a title (film review r6): the champion's file alone, big, with the Annotate names
                    if (ev > roundStart) {
                        var ww = 0
                        while (ww < 30_000 && !game.wallShowing) { Thread.sleep(100); ww += 100 }
                        // 0.5 s after the rail's cell fills (the film take holds it empty longer: -PaorWallStampMs=2600)
                        if (game.wallShowing) { Thread.sleep(WallView.stampMs + 500L); shot("wall") } else thisLogger().warn("AOR autoplay: no wall view after the title")
                    }
                }
                // film script: a take that left the script ends here (the driver tools/film_take.sh deletes it and runs again)
                FilmScript.current()?.let { v ->
                    val last = File(project.basePath ?: "", ".aor/history.log").takeIf { it.exists() }?.readLines()?.lastOrNull { "pick=" in it }.orEmpty()
                    // KEEP: her line must still be in bot.js after the round, by the lineage (the code as written, not as planned)
                    val kept = v.keep?.let { fan -> game.linesBy(fan).isNotEmpty() }
                    // FIRE: her line fired for the champion in this fight (the arena's own per-tick line numbers)
                    val fired = v.fire?.let { fan -> game.lastFightRun?.let { (champ, r) -> FilmScript.firedOn(game.linesBy(fan, champ).keys, r.ticks) } ?: 0 }
                    if (kept != null || fired != null) thisLogger().warn("AOR film: round $played ${v.tag} checks kept=$kept fired=$fired" +
                        (game.lastFightRun?.let { (champ, r) -> v.fire?.let { fan -> " ${fan}Lines=${game.linesBy(fan, champ).keys.map { it + 1 }} acts=${r.ticks.filter { t -> t.aLine?.substringBefore(':')?.toIntOrNull()?.minus(1) in game.linesBy(fan, champ).keys }.map { it.aact }.groupingBy { it }.eachCount()}" } } ?: ""))
                    val why = FilmScript.verdict(v, filmPicked, "winner=challenger" in last, kept, fired)
                    if ((fired ?: 0) > 0) FilmScript.fireMet = true
                    val waits = why != null && FilmScript.waits(v, FilmScript.visitors.drop(played + 1), game.linesBy(v.fire ?: "").isNotEmpty())
                    if (waits) thisLogger().warn("AOR film: round $played ${v.tag}: $why; a later round can still meet it")
                    if (why != null && !waits) {
                        thisLogger().warn("AOR film: RETAKE round $played ${v.tag}: $why")
                        ApplicationManager.getApplication().invokeLater { ApplicationManager.getApplication().exit(true, true, false) }
                        return@Thread
                    }
                    thisLogger().warn("AOR film: round $played ${v.tag} on script")
                }
                played++
                thisLogger().warn("AOR autoplay: round $played clicked $pick")
            }
            // the ready screen once the corner card has gone (10 s after it moved there)
            while (!game.readyForNext || game.arena.replaying) Thread.sleep(500)
            Thread.sleep(1200)   // as in the loop: past the shrink into the corner (08.12 split run: 24_ready caught it mid-way)
            shot("ready"); var w = 0
            while (game.arena.card != null && w < 30_000) { Thread.sleep(250); w += 250 }
            shot("cardgone")
            Thread.sleep((System.getProperty("aor.endwait") ?: "25").toLong() * 1000); shot("end")
            thisLogger().warn("AOR autoplay: done $played rounds")
        }.start()
    }

    private fun waitForGame(project: Project): Game {
        while (true) {
            val g = Game.of(project)
            if (g.root.isShowing) return g
            Thread.sleep(500)
        }
    }

    private fun findButton(label: String): AbstractButton? = Window.getWindows().filter { it.isShowing }.firstNotNullOfOrNull { find(it, label) }

    private fun find(c: java.awt.Container, label: String): AbstractButton? {
        for (ch in c.components) {
            if (ch is AbstractButton && ch.text == label && ch.isShowing) return ch
            if (ch is java.awt.Container) find(ch, label)?.let { return it }
        }
        return null
    }

    private val recordScale = (System.getProperty("aor.recordScale")?.toDoubleOrNull() ?: 1.0).coerceIn(1.0, 3.0)

    private fun snap(f: File, format: String = "png", scale: Double = 1.0) {
        paint(format, scale)?.let { ImageIO.write(it, format, f) }
    }

    /** Paints the top-most showing window (the round dialog when it is open, otherwise the IDE frame) into an image; EDT only. */
    private fun paint(format: String, scale: Double): BufferedImage? {
        val shown = Window.getWindows().filter { it.isShowing && it.width > 300 }
        val w = shown.lastOrNull { it is java.awt.Dialog } ?: shown.lastOrNull { it is java.awt.Frame } ?: return null
        val img = BufferedImage((w.width * scale).toInt(), (w.height * scale).toInt(), if (format == "jpg") BufferedImage.TYPE_INT_RGB else BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        if (scale != 1.0) {
            g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            g.scale(scale, scale)
        }
        w.paint(g); g.dispose()
        return img
    }
}
