package live.automateai.aor

/** READ THE CHAMP (review r9: result "because" line). The result banner says whether the fan's pick answered the champion's
 *  habit, from the tag of the option they picked: "beat KAI's habit · when KAI swings, you shield". null without a tag. */
object HabitCopy {
    fun because(name: String, tag: String?, won: Boolean): String? {
        val t = tag?.lowercase()?.replace("{who}", name)?.replace(": you ", ", you ") ?: return null
        return if (won) "beat $name's habit · $t" else "$name's habit held · $t"
    }
}
