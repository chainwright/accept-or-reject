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

    private val THEY = mapOf("SWINGS" to 'a', "DODGES" to 'd', "SHIELDS" to 's', "STEPS IN" to 'f', "BACKS OFF" to 'r', "WAITS" to 'i')
    private val YOU = mapOf("SWING" to 'a', "DODGE" to 'd', "SHIELD" to 's', "STEP IN" to 'f', "BACK OFF" to 'r', "WAIT" to 'i')

    /** The phone card's READ line in 2 letters for the QR (5 bytes with "&a="): the champion's move, then the fan's answer,
     *  each one of a d s f r i (attack dodge shield forward retreat idle, lane.js VERB / YOU). "WHEN KAI SWINGS: YOU SHIELD" → "as". */
    fun code(tag: String?): String {
        val m = Regex("^WHEN .+? (SWINGS|DODGES|SHIELDS|STEPS IN|BACKS OFF|WAITS): YOU (.+)$").find(tag?.trim().orEmpty()) ?: return ""
        val a = THEY[m.groupValues[1]] ?: return ""; val b = YOU[m.groupValues[2]] ?: return ""
        return "$a$b"
    }
}
