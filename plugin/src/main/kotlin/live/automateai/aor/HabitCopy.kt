package live.automateai.aor

/** READ THE CHAMP (review r9: result "because" line). The result banner says whether the fan's pick answered the champion's
 *  habit, from the tag of the option they picked: "beat KAI's habit · when KAI swings, you shield". null without a tag. */
object HabitCopy {
    fun because(name: String, tag: String?, won: Boolean): String? {
        val t = tag?.lowercase()?.replace("{who}", name)?.replace(": you ", ", you ") ?: return null
        return if (won) "beat $name's habit · $t" else "$name's habit held · $t"
    }

    /** The visitor card's top line: "WHEN KAI SWINGS: YOU SHIELD" → "A · YOU SHIELD WHEN KAI SWINGS". The verdict under it
     *  ("LEO WON") then reads as the because (IDE run 6: the banner's because line sat behind the result cards). */
    fun label(letter: String, tag: String?): String? {
        val m = Regex("^WHEN (.+): (YOU .+)$").find(tag?.trim().orEmpty()) ?: return null
        return "$letter · ${m.groupValues[2]} WHEN ${m.groupValues[1]}"
    }
}
