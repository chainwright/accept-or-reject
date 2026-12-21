package live.automateai.aor

/** The arena's line under each fighter: "fired: line 6 · shield · ZOE" (film review r11, WOW §8 item 1). The name is whose line
 *  of that fighter's code fired: a fan's tag from the lineage (the same names as the wall view's rail and the code pane's chips),
 *  KAI for the starter's lines. It reads at 480p in a real arena crop, where the chip in the code pane is ~11 px. */
object FiredLabel {
    /** the arena's "line:col" (1-based line) as a 0-based index into the bot's file, or null when the arena did not say */
    fun index(line: String?): Int? = line?.substringBefore(':')?.toIntOrNull()?.minus(1)

    /** Who owns [line] in a bot whose fan lines are [by] (0-based index → tag): a fan, else the starter (KAI).
     *  No name when [by] is null (the habit tape's plain bot) or the arena gave no line. */
    fun author(line: String?, by: Map<Int, String>?): String? {
        val i = index(line) ?: return null
        return by?.let { it[i] ?: WallView.STARTER }
    }

    fun text(line: String?, act: String, author: String?): String =
        "fired: line ${line?.substringBefore(':') ?: "–"} · $act" + (author?.let { " · $it" } ?: "")

    /** [text] within [maxW] as [width] measures it. The action gives way first ("shi… · ZOE"), then the "fired: " and the action
     *  go; the name is never cut. */
    fun fit(line: String?, act: String, author: String?, maxW: Int, width: (String) -> Int): String {
        val full = text(line, act, author)
        if (width(full) <= maxW || author == null) return full
        for (n in act.length - 1 downTo 1) text(line, act.take(n) + "…", author).let { if (width(it) <= maxW) return it }
        val n = line?.substringBefore(':') ?: "–"
        return listOf("fired: line $n · $author", "line $n · $author").firstOrNull { width(it) <= maxW } ?: author
    }
}
