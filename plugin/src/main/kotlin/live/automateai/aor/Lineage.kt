package live.automateai.aor

import java.io.File

/**
 * The Living Champion (review r8, direction 1): the crowd writes one bot all day. Every branch a fan brought in keeps the fan's
 * tag and the time it entered, so the champion's code reads as "4 lines picked by 4 fans". A line that leaves the code (replaced on a
 * new title, or dropped as a dead copy) goes to the graveyard with how long it lived.
 *
 * Stored as tab-separated lines in the booth's work folder (one file, survives an IDE restart, like history.log):
 *   in\tTAG\tHH:mm\tcode          a line entered the champion
 *   out\tTAG\tHH:mm\tHH:mm\tcode  a line left it (entered, left)
 * A line is known by its code without the comment, whitespace collapsed: comments change, the branch does not.
 */
class Lineage(private val file: File) {
    data class Author(val tag: String, val at: String)
    data class Fallen(val tag: String, val from: String, val to: String, val code: String)

    companion object {
        fun key(line: String): String = line.substringBefore("//").trim().replace(Regex("\\s+"), " ")
        private fun isBranch(line: String) = DeadBranches.cond(line) != null
    }

    private fun rows() = if (file.exists()) file.readLines().map { it.split('\t') } else emptyList()

    /** Who wrote each branch of [bot], by line index. Branches with no fan behind them (the starter's) are absent. */
    fun authors(bot: String): Map<Int, Author> {
        val live = HashMap<String, Author>()
        for (r in rows()) when {
            r.size >= 4 && r[0] == "in" -> live[r[3]] = Author(r[1], r[2])
            r.size >= 5 && r[0] == "out" -> if (live[r[4]]?.tag == r[1]) live.remove(r[4])
        }
        val out = HashMap<Int, Author>()
        bot.split("\n").forEachIndexed { i, l -> if (isBranch(l)) live[key(l)]?.let { out[i] = it } }
        return out
    }

    /** A new title: [tag]'s line [line] of [newBot] entered at [now]; every authored branch of [oldBot] that is gone from
     *  [newBot] falls. Returns the fallen lines, newest first. */
    fun crown(oldBot: String, newBot: String, line: Int?, tag: String, now: String): List<Fallen> {
        val before = authors(oldBot)
        val newKeys = newBot.split("\n").filter(::isBranch).map(::key).toSet()
        val oldLines = oldBot.split("\n")
        val fallen = before.filter { (i, _) -> key(oldLines[i]) !in newKeys }
            .map { (i, a) -> Fallen(a.tag, a.at, now, key(oldLines[i])) }
        val add = StringBuilder()
        for (f in fallen) add.append("out\t${f.tag}\t${f.from}\t${f.to}\t${f.code}\n")
        newBot.split("\n").getOrNull(line ?: -1)?.takeIf(::isBranch)?.let { add.append("in\t$tag\t$now\t${key(it)}\n") }
        file.appendText(add.toString())
        return fallen
    }

    /** The graveyard, newest first. */
    fun graveyard(): List<Fallen> = rows().filter { it.size >= 5 && it[0] == "out" }.map { Fallen(it[1], it[2], it[3], it[4]) }.reversed()

    /** "4 lines picked by 3 fans" for the champion's header; empty while no fan has a line in it. Junie wrote the lines, the fans
     *  picked them (review r9 hound S7: "lines by fans" overstated it). */
    fun credit(bot: String): String {
        val a = authors(bot); if (a.isEmpty()) return ""
        val fans = a.values.map { it.tag }.toSet().size
        return "${a.size} line${if (a.size == 1) "" else "s"} picked by ${fans} fan${if (fans == 1) "" else "s"}"
    }
}
