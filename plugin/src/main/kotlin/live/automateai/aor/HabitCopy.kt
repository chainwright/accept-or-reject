package live.automateai.aor

/** READ THE CHAMP (review r9: result "because" line). The result banner says whether the fan's pick answered the champion's
 *  habit, from the tag of the option they picked: "beat KAI's habit · when KAI swings, you shield". null without a tag. */
object HabitCopy {
    fun because(name: String, tag: String?, won: Boolean): String? {
        val t = tag?.lowercase()?.replace("{who}", name)?.replace(": you ", ", you ") ?: return null
        return if (won) "beat $name's habit · $t" else "$name's habit held · $t"
    }

    /** r10b (03 ADV-03-1, P0): a loser was never told why. When the change the fan did not pick won most of the 5 test fights,
     *  the result says what that one did: "winning read: dodge when kai can hit · 5/5 in tests". [otherCond] is
     *  lane.js conds() ("{who} CAN HIT|DODGE"), else [otherTag]; null when neither says anything or the other did not win. */
    fun lesson(name: String, otherWin: Double?, otherCond: String?, otherTag: String?): String? {
        if (otherWin == null || otherWin < 0.8) return null
        val what = otherCond?.split('|')?.takeIf { it.size == 2 }?.let { (c, act) ->
            val w = c.replace("{who}", name); "${act.lowercase()} ${if (w.startsWith("ANY TIME")) w.lowercase() else "when " + w.lowercase()}" }
            ?: otherTag?.lowercase()?.replace("{who}", name.lowercase())?.replace(": you ", ", you ") ?: return null
        // short: it shares a 2-line row on the result card with the QR beside it (r10b fix_run11)
        return "winning read: $what · ${Math.round(otherWin * 5)}/5 in tests"
    }

    /** What the 5 test fights say about the pair, for the offer's sub-line. A pair that decides the fight: only that both were
     *  tried (never which one won). One that does not: the truth, so the press is not a hidden no-win. */
    fun stake(name: String, matters: Boolean, winA: Double?, winB: Double?): String {
        if (matters || winA == null || winB == null) return "both tried 5× on $name"
        return when {
            winA < 0.2 && winB < 0.2 -> "$name beat both in tests · a tough one"
            winA >= 0.8 && winB >= 0.8 -> "both beat $name in tests"
            else -> "both did about the same in tests"
        }
    }

    /** The winning read for the phone card in 3 characters (QR budget): the move (a d s f r i), the condition (one letter, the same
     *  table as card/index.html LESSON) and the wins out of 5, e.g. "dk5" = DODGE WHEN KAI CAN HIT · 5/5. "" when [lesson] would be null
     *  or a condition is not one of the table's; two conditions joined with & take two letters. */
    val CONDS = mapOf("{who} CAN HIT" to 'k', "{who} CAN'T HIT" to 'K', "YOU CAN HIT" to 'y', "YOU CAN'T HIT" to 'Y', "{who} IS ABOUT TO HIT" to 'a',
        "YOU'RE ABOUT TO HIT" to 'u', "{who} CAN DODGE" to 'd', "{who} CAN'T DODGE" to 'D', "YOU CAN DODGE" to 'o', "YOU CAN'T DODGE" to 'O',
        "YOU'RE HURT" to 'h', "{who} IS HURT" to 'H', "YOU'RE FRESH" to 'f', "{who} IS FRESH" to 'F', "{who}'S GUARD IS BROKEN" to 'b',
        "{who}'S GUARD HOLDS" to 'g', "ANY TIME UP CLOSE" to 'c')
    fun lessonCode(otherWin: Double?, otherCond: String?): String {
        if (otherWin == null || otherWin < 0.8) return ""
        val (c, act) = otherCond?.split('|')?.takeIf { it.size == 2 } ?: return ""
        // r10c K6 / ADV-05-7: two conditions joined with & get two letters ("dhk5"), so a loss like visitor 5's still carries its read
        val parts = c.split(" & "); if (parts.size > 2) return ""
        val m = YOU[act] ?: return ""; val k = parts.map { CONDS[it] ?: return "" }.joinToString("")
        return "$m$k${Math.round(otherWin * 5)}"
    }

    /** Step 2 of the ready strip once the pair is known: "A DODGE OR B SWING", from the conditions' actions or the tags; the
     *  plain "YOU ACCEPT ONE" when there is no move for either side or both do the same. */
    fun stepTwo(condA: String?, condB: String?, tagA: String?, tagB: String?): String {
        fun act(cond: String?, tag: String?) = cond?.substringAfter('|', "")?.takeIf { it.isNotBlank() }
            ?: tag?.let { Regex(": YOU (.+)$").find(it)?.groupValues?.get(1) }
        val a = act(condA, tagA); val b = act(condB, tagB)
        return if (a == null || b == null || a == b) "YOU ACCEPT ONE" else "A $a OR B $b"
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
    /** r10c 03 ADV-03-2: the title plate showed the champion's lines as code cut before the move ("me.near && enemy.cooldown < 1 ? 'd…").
     *  A line of bot.js in words, the way lane.js condOf() reads it, for whoever the champion fights next: "DODGE WHEN THE ENEMY CAN HIT",
     *  "SWING WHEN HURT", "SHIELD ANY TIME UP CLOSE". null when a part of the condition is not one we can say. */
    fun words(line: String): String? {
        val c = line.substringBefore("//")
        val act = Regex("\\?\\s*'(\\w+)'").find(c)?.groupValues?.get(1) ?: return null
        val move = mapOf("attack" to "SWING", "dodge" to "DODGE", "shield" to "SHIELD", "forward" to "STEP IN", "retreat" to "BACK OFF", "idle" to "WAIT")[act] ?: return null
        val cond = c.substringBefore("?")
        val out = mutableListOf<String>()
        for (m in Regex("(!?)\\b(me|enemy)\\.(cooldown|dodgeCooldown|hp|guardBroken)\\b\\s*(<=|>=|<|>|===|==)?\\s*(\\d+(?:\\.\\d+)?)?").findAll(cond)) {
            val (not, who0, k, op, nn) = m.destructured
            val en = who0 == "enemy"; val low = op == "<" || op == "<="; val high = op == ">" || op == ">="
            val n = nn.toDoubleOrNull()
            out += when {
                k == "cooldown" && low -> if (en) (if (n != null && n <= 1) "THE ENEMY CAN HIT" else "THE ENEMY IS ABOUT TO HIT") else (if (n != null && n <= 1) "READY TO HIT" else "ABOUT TO HIT")
                k == "cooldown" && high -> if (en) "THE ENEMY CAN'T HIT" else "RECOVERING"
                k == "dodgeCooldown" && low -> if (en) "THE ENEMY CAN DODGE" else "ABLE TO DODGE"
                k == "dodgeCooldown" && high -> if (en) "THE ENEMY CAN'T DODGE" else "UNABLE TO DODGE"
                k == "hp" && low -> if (en) "THE ENEMY IS HURT" else "HURT"
                k == "hp" && high -> if (en) "THE ENEMY IS FRESH" else "FRESH"
                k == "guardBroken" && op.isEmpty() -> if (en) (if (not == "!") "THE ENEMY'S GUARD HOLDS" else "THE ENEMY'S GUARD IS BROKEN") else (if (not == "!") "GUARD UP" else "GUARD BROKEN")
                else -> return null
            }
        }
        // a field we do not read (enemy.x, me.lastAction) must not vanish into "ANY TIME UP CLOSE"
        val rest = cond.replace(Regex("(!?)\\b(me|enemy)\\.(cooldown|dodgeCooldown|hp|guardBroken)\\b"), "").replace(Regex("\\bme\\.near\\b"), "")
        if (Regex("\\b(me|enemy)\\.\\w+").containsMatchIn(rest)) return null
        if (out.isEmpty()) return if (Regex("\\bme\\.near\\b").containsMatchIn(cond)) "$move ANY TIME UP CLOSE" else null
        return "$move WHEN ${out.joinToString(" & ")}"
    }
}
