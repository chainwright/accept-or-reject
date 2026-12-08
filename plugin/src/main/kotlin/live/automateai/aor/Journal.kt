package live.automateai.aor

/**
 * Every number the booth shows comes from .aor/history.log, so a restart of the IDE never resets the story:
 * visitor count, the champion's defences (and so how tired it is), the champion's name and the ticker lines.
 */
object Journal {
    private val visitor = Regex("visitor=(\\d+)")
    private val winner = Regex("winner=(\\w+)")
    private val name = Regex("name=(\\S+)")

    /** Visitors who have fought. */
    fun rounds(lines: List<String>) = lines.count { winner.containsMatchIn(it) }

    /** Fights the current champion has won since it took the title. */
    fun reign(lines: List<String>): Int =
        lines.mapNotNull { winner.find(it)?.groupValues?.get(1) }.takeLastWhile { it == "champion" }.size

    /** visitor number → the tag they typed: at the crowning, or after a loss or standoff (review r7: every player gets one). */
    fun names(lines: List<String>): Map<String, String> = lines.filter { it.contains(" crowned") || it.contains(" tagged") }
        .mapNotNull { l -> visitor.find(l)?.groupValues?.get(1)?.let { v -> name.find(l)?.groupValues?.get(1)?.let { v to it } } }.toMap()

    /** Newest first: "#7 KAI TOOK THE TITLE", "#6 MAY lost", "#5 standoff" (the result card says STANDOFF, so the ticker does too). */
    fun ticker(lines: List<String>, n: Int = 5): List<String> {
        val names = names(lines)
        return lines.filter { winner.containsMatchIn(it) }.takeLast(n).reversed().map {
            val v = visitor.find(it)?.groupValues?.get(1); val w = winner.find(it)?.groupValues?.get(1)
            "#$v ${names[v]?.let { "$it " } ?: ""}${if (w == "challenger") "TOOK THE TITLE" else if (it.contains("reason=standoff")) "standoff" else "lost"}"
        }
    }
}
