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

    /** Today's fights and today's new titles, by the booth's own clock (review r8: "1 of N today" makes the card a collectible).
     *  Counted from the fight lines, so the fight just appended is included. */
    fun today(lines: List<String>, zone: java.time.ZoneId = java.time.ZoneId.systemDefault(), now: java.time.Instant = java.time.Instant.now()): Pair<Int, Int> {
        val day = now.atZone(zone).toLocalDate()
        val fights = lines.filter { winner.containsMatchIn(it) && runCatching { java.time.Instant.parse(it.substringBefore(' ')).atZone(zone).toLocalDate() == day }.getOrDefault(false) }
        return fights.size to fights.count { winner.find(it)?.groupValues?.get(1) == "challenger" }
    }

    /** Fights the current champion has won since it took the title. */
    fun reign(lines: List<String>): Int =
        lines.mapNotNull { winner.find(it)?.groupValues?.get(1) }.takeLastWhile { it == "champion" }.size

    /** visitor number → the tag they typed: at the crowning, or after a loss or standoff (review r7: every player gets one). */
    fun names(lines: List<String>): Map<String, String> = lines.filter { it.contains(" crowned") || it.contains(" tagged") }
        .mapNotNull { l -> visitor.find(l)?.groupValues?.get(1)?.let { v -> name.find(l)?.groupValues?.get(1)?.let { v to it } } }.toMap()

    /** Every tag that took the title here, oldest first (the starter KAI is not in the log). */
    fun titles(lines: List<String>): List<String> = lines.filter { it.contains(" crowned") }.mapNotNull { name.find(it)?.groupValues?.get(1) }

    /** Newest first: "#7 KAI TOOK THE TITLE", "#6 MAY lost", "#5 standoff" (the result card says STANDOFF, so the ticker does too). */
    fun ticker(lines: List<String>, n: Int = 5): List<String> {
        val names = names(lines)
        return lines.filter { winner.containsMatchIn(it) }.takeLast(n).reversed().map {
            val v = visitor.find(it)?.groupValues?.get(1); val w = winner.find(it)?.groupValues?.get(1)
            "#$v ${names[v]?.let { "$it " } ?: ""}${if (w == "challenger") "TOOK THE TITLE" else if (it.contains("reason=standoff")) "standoff" else "challenged"}"
        }
    }
}
