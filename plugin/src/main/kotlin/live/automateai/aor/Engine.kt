package live.automateai.aor

import java.io.File
import java.util.concurrent.TimeUnit

/** One tick of a fight as the arena reports it. Champion is "a", challenger is "b". */
/** aLine/bLine: "line:col" of the branch that produced the move (null if unknown). */
data class Tick(val ax: Double, val ahp: Int, val aact: String, val bx: Double, val bhp: Int, val bact: String, val events: List<String>, val aLine: String? = null, val bLine: String? = null)

data class FightResult(val winner: String, val reason: String, val champHp: Int, val challHp: Int, val ticks: List<Tick>) {
    val challengerWon get() = winner == "challenger"
}

data class Offer(val a: File, val b: File, val source: String, val secs: Double, val winA: Double?, val winB: Double?, val whyA: String, val whyB: String, val matters: Boolean = true,
                 /** READ THE CHAMP: the champion's habit ("{who} SWINGS WHENEVER YOU'RE CLOSE") and what each option does then */
                 val habit: String? = null, val tagA: String? = null, val tagB: String? = null,
                 /** 2 s of the champion showing that habit, played before the clock starts */
                 val tape: FightResult? = null,
                 /** r10b: "condition|ACTION" per option ("{who} CAN HIT|DODGE"), only when the two conditions differ */
                 val condA: String? = null, val condB: String? = null)

/** Thin bridge to the Node side (arena/arena.js and arena/lane.js). Everything heavy runs off the UI thread. */
object Engine {
    /** Folder that holds arena.js and lane.js. Set with -Daor.home, otherwise <project>/arena. */
    fun home(projectDir: File): File = System.getProperty("aor.home")?.let(::File) ?: File(projectDir, "arena")

    private fun node(): String = System.getProperty("aor.node")
        ?: listOf("/usr/local/bin/node", "/opt/homebrew/bin/node", "/usr/bin/node").firstOrNull { File(it).canExecute() } ?: "node"

    private fun run(dir: File, timeoutSec: Long, vararg args: String): List<String> {
        val p = ProcessBuilder(listOf(node()) + args).directory(dir).redirectErrorStream(true).start()
        // read on the side: readLines() before waitFor() waited for the pipe to close, so a child that printed its result and
        // never exited (or left a helper holding the pipe) froze the booth with the timeout never checked (08.12 bench)
        val out = java.util.concurrent.CompletableFuture.supplyAsync { p.inputStream.bufferedReader().readLines() }
        fun kill() { p.descendants().forEach { it.destroyForcibly() }; p.destroyForcibly() }
        if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) { kill(); error("timed out: ${args.firstOrNull()}") }
        return runCatching { out.get(5, TimeUnit.SECONDS) }.getOrElse { kill(); error("output not closed: ${args.firstOrNull()}") }
    }

    /** The seeds lane.js tests each option on (SEEDS in arena/lane.js). r10 P0-2: the live fight ran on seed = visitor number, a
     *  fight nobody had tested, so an option that won 5 of 5 tests lost 0-20 (visitor 2). The live fight is now one of the 5. */
    val TEST_SEEDS = listOf(11, 12, 13, 14, 15)
    fun liveSeed(round: Int) = TEST_SEEDS[Math.floorMod(round - 1, TEST_SEEDS.size)]

    fun fight(home: File, champion: File, challenger: File, seed: Int, defenses: Int = 0): FightResult {
        val lines = run(home, 30, "arena.js", champion.absolutePath, challenger.absolutePath, "--seed", seed.toString(), "--tired", defenses.toString(), "--lines")
        return parse(lines)
    }

    /** READ THE CHAMP: the habit tape lane.js wrote next to pair.json (arena --lines format), or null */
    fun tape(out: File): FightResult? = File(out, "tape.txt").takeIf { it.exists() }?.let { f ->
        runCatching { parse(f.readLines()) }.getOrNull()?.takeIf { it.ticks.size >= 10 } }

    /** arena.js --lines: a RESULT header, then one T line per tick */
    fun parse(lines: List<String>): FightResult {
        val head = lines.first { it.startsWith("RESULT ") }.split(" ")
        val ticks = lines.filter { it.startsWith("T ") }.map {
            val f = it.split(" ")
            Tick(f[1].toDouble(), f[2].toInt(), f[3], f[4].toDouble(), f[5].toInt(), f[6], if (f[7] == "-") emptyList() else f[7].split(","), f.getOrNull(8)?.takeIf { it != "-" }, f.getOrNull(9)?.takeIf { it != "-" })
        }
        return FightResult(head[1], head[2], head[3].toInt(), head[4].toInt(), ticks)
    }

    /** Asks Junie (through lane.js) for the next pair against [champion]. Blocks for ~20 s; call it in the background. */
    fun preparePair(home: File, champion: File, lastFight: String, out: File, defenses: Int = 0): Offer? {
        out.mkdirs()
        // the last pair's pair.json goes first: a lane that dies must not hand the booth that pair again (08.12 bench)
        File(out, "pair.json").delete()
        run(home, 180, "lane.js", "prepare", champion.absolutePath, lastFight, out.absolutePath, "--tries", "1", "--tired", defenses.toString())
        val meta = File(out, "pair.json").takeIf { it.exists() }?.readText() ?: return null
        val source = Regex("\"source\":\\s*\"(\\w+)\"").find(meta)?.groupValues?.get(1) ?: "NONE"
        if (source == "NONE") return null
        val secs = Regex("\"secs\":\\s*([\\d.]+)").find(meta)?.groupValues?.get(1)?.toDouble() ?: 0.0
        val wa = Regex("\"A\":\\s*([\\d.]+)").find(meta)?.groupValues?.get(1)?.toDouble()
        val wb = Regex("\"B\":\\s*([\\d.]+)").find(meta)?.groupValues?.get(1)?.toDouble()
        fun why(n: String) = File(out, n).takeIf { it.exists() }?.readText()?.trim().orEmpty()
        val matters = !meta.contains("\"matters\": false")
        val (habit, tagA, tagB) = readCopy(meta)
        val (condA, condB) = readConds(meta)
        return Offer(File(out, "A.js"), File(out, "B.js"), source, secs, wa, wb, why("why_A.txt"), why("why_B.txt"), matters, habit, tagA, tagB, tape(out), condA, condB)
    }

    /** pair.json's habit text and the two option tags (lane.js write(); null when the lane found no clear habit) */
    fun readCopy(meta: String): Triple<String?, String?, String?> {
        val habit = Regex("\"habit\":\\s*\\{[^}]*?\"text\":\\s*\"([^\"]*)\"").find(meta)?.groupValues?.get(1)
        val t = Regex("\"tags\":\\s*\\{\\s*\"A\":\\s*\"([^\"]*)\",\\s*\"B\":\\s*\"([^\"]*)\"").find(meta)
        return Triple(habit, t?.groupValues?.get(1), t?.groupValues?.get(2))
    }

    /** r10b: lane.js conds(): what each changed line waits for, in plain words, with its action ("{who} CAN HIT|DODGE"). */
    fun readConds(meta: String): Pair<String?, String?> {
        val t = Regex("\"conds\":\\s*\\{\\s*\"A\":\\s*\"([^\"]*)\",\\s*\"B\":\\s*\"([^\"]*)\"").find(meta) ?: return null to null
        return t.groupValues[1] to t.groupValues[2]
    }

    /** The one line that differs between the champion and a variant, for the scoreboard. */
    fun changedLine(champion: File, variant: File): String {
        val a = champion.readLines(); val b = variant.readLines()
        return b.filterIndexed { i, l -> l != a.getOrNull(i) }.firstOrNull()?.trim() ?: "(no change)"
    }

    /** Where a one-line change sits: [at] is its line in the variant; [replaces] is the champion line it replaces, or null for an insert. */
    data class Change(val at: Int, val line: String, val replaces: Int?)

    fun change(champion: List<String>, variant: List<String>): Change? {
        val i = variant.indices.firstOrNull { variant[it] != champion.getOrNull(it) } ?: return null
        return when (variant.size) {
            champion.size + 1 -> Change(i, variant[i], null)
            champion.size -> Change(i, variant[i], i)
            else -> null
        }
    }

    /** hp a champion loses per defense (mirrors TIRED_STEP/TIRED_MAX in arena.js) */
    fun tired(defenses: Int) = 8 * defenses.coerceIn(0, 6)

    fun describe(r: FightResult): String =
        "${if (r.challengerWon) "the challenger" else "the champion"} won by ${r.reason} at tick ${r.ticks.size}; champion hp ${r.champHp}, challenger hp ${r.challHp}."
}
