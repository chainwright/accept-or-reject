package live.automateai.aor

/**
 * The eviction beat (review r9 ADV-12-7, R03 Move 5: "the joy beat, highest value per hour"). On a new title the tag on the
 * fan's line in the champion's code does not just appear: the tag it replaced is struck through, `OUT · LEO · held 4 min`
 * shows, then the new fan's tag types itself in, all within [TOTAL_MS]. Pure timing and copy here; Game paints the frames.
 */
object Eviction {
    const val STRIKE_MS = 250L      // the old tag alone, then the strike line runs across it
    const val OUT_MS = 550L         // "OUT · LEO · held 4 min" stands until here
    const val TOTAL_MS = 1200L      // the new tag has fully typed in by here
    /** r10: the end-of-line pill is ~14 px tall on a booth screen, unreadable at 2 m. A banner under the new line repeats the
     *  beat at [BANNER_SCALE]× the code size and stays [HOLD_MS] after the beat, so the crowd can read who went over whom. */
    const val HOLD_MS = 2600L
    const val BANNER_SCALE = 2.0f

    enum class Look { OLD, STRUCK, TYPING, DONE }
    data class Frame(val text: String, val look: Look)

    /** Minutes between two "HH:mm" stamps on the booth's clock (a reign past midnight wraps). */
    fun heldMinutes(from: String, to: String): Int? {
        fun m(s: String) = s.split(':').takeIf { it.size == 2 }?.let { (h, mm) -> h.toIntOrNull()?.let { hh -> mm.toIntOrNull()?.let { hh * 60 + it } } }
        val a = m(from) ?: return null; val b = m(to) ?: return null
        return ((b - a) % 1440 + 1440) % 1440
    }

    /** The fan whose line left, and for how long it held; with no fan behind the replaced line, the old champion's name. */
    fun outLabel(fallen: Lineage.Fallen?, oldChamp: String): String {
        if (fallen == null) return "OUT · $oldChamp"
        val held = heldMinutes(fallen.from, fallen.to) ?: return "OUT · ${fallen.tag}"
        return "OUT · ${fallen.tag} · held ${if (held < 1) "<1" else "$held"} min"
    }

    /** An inserted line took no one's place: it now stands above the old champion's lines and is checked first. The beat says
     *  that, with no strike (19.12 IDE run: 6 of 6 titles were inserts, so a strike-only beat would almost never play). */
    fun overLabel(oldChamp: String) = "NOW ABOVE $oldChamp"   // r10b 03: "OVER · KAI" read as "KAI is finished"

    /** r10 K4: did the title take a line's place? An inserted branch leaves the line that stood at [line] in [oldBot] alive in
     *  [newBot] (one line lower), so nothing is out and "OUT · TOM" with TOM's line still there was false. */
    fun tookAPlace(oldBot: String, newBot: String, line: Int?): Boolean {
        val was = oldBot.split("\n").getOrNull(line ?: -1)?.let(Lineage::key)?.takeIf { it.isNotBlank() } ?: return false
        val now = newBot.split("\n").map(Lineage::key)
        return now.count { it == was } < oldBot.split("\n").map(Lineage::key).count { it == was }
    }

    /** The fallen line the new one replaced: the one that stood at [line] in [oldBot], else the newest fallen, else none. */
    fun replaced(fallen: List<Lineage.Fallen>, oldBot: String, line: Int?): Lineage.Fallen? {
        val was = oldBot.split("\n").getOrNull(line ?: -1)?.let(Lineage::key)
        return fallen.firstOrNull { it.code == was } ?: fallen.firstOrNull()
    }

    /** The banner [t] ms into the beat: left = what happened to the old tag (from the strike on), right = the new tag as typed.
     *  Null once the hold is over: the banner goes and the code is as it always is. */
    data class Banner(val old: String, val struck: Boolean, val new: String)
    fun banner(t: Long, oldTag: String, out: String, newTag: String): Banner? {
        if (t >= TOTAL_MS + HOLD_MS) return null
        val f = frame(t, oldTag, out, newTag)
        val struck = out.startsWith("OUT · ")
        return when (f.look) {
            Look.OLD -> Banner(oldTag, false, "")
            Look.STRUCK -> Banner(out, struck, "")
            else -> Banner(out, struck, f.text)
        }
    }

    /** What the tag on the new line shows [t] ms into the beat. */
    fun frame(t: Long, oldTag: String, out: String, newTag: String): Frame {
        val final = "← $newTag"
        return when {
            t < STRIKE_MS -> Frame(oldTag, Look.OLD)
            t < OUT_MS -> Frame(out, Look.STRUCK)
            t < TOTAL_MS -> {
                // the arrow first, then one letter per step, finishing a step before TOTAL_MS so the last letter is seen
                val steps = final.length
                val n = (((t - OUT_MS) * steps) / (TOTAL_MS - OUT_MS - 50) + 1).toInt().coerceIn(1, steps)
                Frame(final.take(n), Look.TYPING)
            }
            else -> Frame(final, Look.DONE)
        }
    }
}
