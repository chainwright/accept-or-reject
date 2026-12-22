package live.automateai.aor

import java.io.File
import java.util.Locale

/**
 * Junie's session for the next visitor, as the lane writes it (review r8 ADV-01-3: "Junie is a status-bar sentence; nobody
 * sees it work"). lane.js appends one JSON line per step to next/session.jsonl: {"t": seconds since the start, "say": "…"}.
 * The ready screen shows these rows in the challenger pane: scouting, Junie's runs, the files as they appear, the test fights.
 */
object JunieSession {
    data class Row(val t: Double, val say: String) {
        val good get() = say.endsWith("✓") || say.startsWith("ready · LIVE")
        val bad get() = !say.endsWith(" not used") && (say.contains("not used") || say.contains("-s limit") || say.contains("not installed"))
        val ready get() = say.startsWith("ready")
        /** one of the two changed lines, as a diff row: "+ me.near && enemy.cooldown < 1 ? 'shield' :" */
        val diff get() = say.startsWith("+ ")
        /** a quiet row, drawn grey: the folded failures ("2 drafts not used") or a missing Junie CLI */
        val note get() = say.endsWith(" not used") || say.contains("not installed")
    }

    /** the lane found no network for this pair (lane.js NO_NET), so Junie was not asked: nothing on screen may say he is writing */
    fun offline(rows: List<Row>): Boolean = rows.any { it.say.startsWith("no network") }

    private val runRe = Regex("^run (\\d+) · ")

    /** What the booth screen shows (review r9: red "stopped at the 45-s limit" / "not used: missing file" rows on the fan's first
     *  screen read as "Junie is broken"). Every failed run's rows fold into one grey row where the first of them was:
     *  "2 drafts not used". The rest stays as the lane wrote it. */
    fun view(rows: List<Row>): List<Row> {
        val bad = rows.filter { it.bad && !it.say.contains("not installed") }
        if (bad.isEmpty()) return rows
        // live check 18.12 run 2: "run 1 · Junie finished in 3.0 s" stayed on screen for a run whose drafts were not used, and
        // the grey row sat between run 1 and run 2. A run with any failed row folds whole: its finish line and file lines too.
        val badRuns = bad.mapNotNull { r -> runRe.find(r.say)?.groupValues?.get(1) }.toSet()
        val folded = rows.filter { r -> r in bad || runRe.find(r.say)?.groupValues?.get(1)?.let { it in badRuns } == true }
        val runs = bad.map { r -> runRe.find(r.say)?.groupValues?.get(1) ?: r.say }.toSet().size
        val first = rows.indexOf(folded.first())
        val note = Row(bad.last().t, "$runs draft${if (runs == 1) "" else "s"} not used")
        val kept = rows.filter { it !in folded }
        val at = rows.take(first).count { it !in folded }
        return kept.take(at) + note + kept.drop(at)
    }

    /** The ready screen, once the pair is ready (review r10 ADV-01R-7 / ADV-03-6 / ADV-01-7: the raw log under the fan's eyes was
     *  "a wall of monospace a fan can't parse in 10 s"; Air folds an agent's steps into one "Worked for" row). One row says how
     *  long Junie worked, how many runs and how the pair was checked; then the two changed lines; then the ready line. While
     *  Junie is still writing, the full log stays ([view]). */
    fun folded(rows: List<Row>, secs: Double? = null): List<Row> {
        val ready = rows.lastOrNull { it.ready } ?: return view(rows)
        val runs = rows.mapNotNull { r -> runRe.find(r.say)?.groupValues?.get(1) }.toSet().size
        val notUsed = view(rows).firstOrNull { it.note && it.say.endsWith(" not used") }?.say?.substringBefore(" draft")?.toIntOrNull() ?: 0
        val tested = rows.any { it.say.contains("5 test fights") }
        // review r10c ADV-03-8: on a CACHED pair "worked for 47 s · 2 runs · 2 not used" read as "Junie failed" on the fan's screen;
        // the fan sees where the pair came from, the IDE log keeps the runs
        if (ready.say.contains("earlier")) return listOf(Row(ready.t, "▸ a pair Junie wrote earlier${if (tested) " · tested 5× each ✓" else ""}")) +
            rows.filter { it.diff } + ready
        val head = buildList {
            // from the ask, not from the scouting before it: the ready line's "written and tested in 39 s" counts the same way
            // (fix_run9: "worked for 46 s" above "tested in 39 s")
            val asked = rows.firstOrNull { it.say.startsWith("asked Junie") }?.t ?: 0.0
            // r10b 00_ready: "worked for 41 s" over the ticker's "tested in 40 s" for one pair; given the lane's own seconds, both
            // say the same number, formatted the same way
            add("worked for ${if (secs != null) "%.0f".format(secs) else Math.round(ready.t - asked).toString()} s")
            if (runs > 0) add("$runs run${if (runs == 1) "" else "s"}")
            if (notUsed > 0) add("$notUsed not used")
            if (tested) add("tested 5× each ✓")   // r10c 05: 5 per change, 10 in all
        }.joinToString(" · ")
        return listOf(Row(ready.t, "▸ Junie $head")) + rows.filter { it.diff } + ready
    }

    private val re = Regex("\"t\":\\s*([\\d.]+),\\s*\"say\":\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")

    fun parse(lines: List<String>): List<Row> = lines.mapNotNull { l -> re.find(l)?.let { Row(it.groupValues[1].toDouble(), unescape(it.groupValues[2])) } }

    fun read(f: File): List<Row> = if (f.exists()) runCatching { parse(f.readLines()) }.getOrDefault(emptyList()) else emptyList()

    private val wroteRe = Regex("^run \\d+ · (bot_[AB]\\.js): (.+)$")
    /** The newest file Junie has written and its new line, "bot_A.js: me.near ? 'shield' :", or null before the first one. */
    fun wrote(rows: List<Row>): String? = rows.asReversed().firstNotNullOfOrNull { r -> wroteRe.find(r.say)?.let { "${it.groupValues[1]}: ${it.groupValues[2]}" } }

    /** "  7.5 s   asked Junie for two one-line changes · 2 runs at once" */
    fun line(r: Row): String = String.format(Locale.ROOT, "%5.1f s   %s", r.t, r.say)

    /** the time column of [line], so the screen can draw it dimmer than the words */
    const val TIME_COLS = 7

    private fun unescape(s: String): String {
        val b = StringBuilder(); var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c != '\\' || i + 1 >= s.length) { b.append(c); i++; continue }
            when (val n = s[i + 1]) {
                'n' -> b.append(' '); 't' -> b.append(' ')
                'u' -> if (i + 5 < s.length) { s.substring(i + 2, i + 6).toIntOrNull(16)?.let { b.append(it.toChar()) }; i += 4 }
                else -> b.append(n)
            }
            i += 2
        }
        return b.toString()
    }
}
