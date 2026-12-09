package live.automateai.aor

/**
 * A branch whose condition already stands higher in the champion's code never fires: the bot keeps no state and
 * Math.random is fixed, so the higher copy always answers first. Each title change inserts one line, so over a day the
 * champion grew to 30+ lines, most of them dead copies with different comments (08.12 bench D, round 78: 29 branches,
 * 6 distinct conditions), and the TV showed a wall of code. On a new title the dead copies go; the fight does not change.
 */
object DeadBranches {
    private val branch = Regex("""^\s*(.+?)\s*\?\s*(['"])(forward|retreat|attack|dodge|shield)\2\s*:""")

    /** The branch condition with whitespace collapsed, or null for a line that is not a branch. */
    fun cond(line: String): String? = branch.find(line.substringBefore("//"))?.groupValues?.get(1)?.replace(Regex("\\s+"), " ")

    /** [text] without dead copies, and where the line at [keep] (the visitor's, never dropped) ended up. */
    fun prune(text: String, keep: Int?): Pair<String, Int?> {
        val seen = HashSet<String>(); val out = ArrayList<String>(); var at: Int? = null
        text.split("\n").forEachIndexed { i, l ->
            val c = cond(l)
            val dead = c != null && !seen.add(c) && i != keep
            if (!dead) { if (i == keep) at = out.size; out.add(l) }
        }
        return out.joinToString("\n") to at
    }
}
