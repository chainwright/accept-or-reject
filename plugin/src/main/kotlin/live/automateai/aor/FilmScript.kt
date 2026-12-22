package live.automateai.aor

/**
 * Dev only, for the film's 4K take (SCRIPT_v10 Production 2): -PaorFilm="AMY-,ZOE+SHIELD,BEN-,CAL-,MAY+KEEP:ZOE,DAN-FIRE:ZOE"
 * scripts the autoplay visitors. Without the property autoplay stays random.
 *
 * Each entry is `TAG` `+|-|?` `[part/part/...]`:
 *  - `+` picks the option the pair's 5 test fights favour (the visitor should win), `-` the other (the visitor should lose);
 *  - a plain part is a word the picked option's tag should contain (SHIELD), used to break a tie in the test fights;
 *  - `?` instead of `+|-`: picks the favoured option like `+`, and either outcome is on script. For the rounds after the story,
 *    which only add real titles to the git log, so a lost fight there does not throw away a good take.
 *  - `KEEP:ZOE`: the visitor's title must not evict ZOE's line from the champion's code. Before the pick each option is run
 *    through the same pipeline a title uses (first changed line kept, dead copies dropped: [DeadBranches.prune]), so an option
 *    that replaces ZOE's line, or shadows it with the same condition higher up, is known before the fight. Only options that
 *    keep her line are picked; if neither does, the round is off script. After the round bot.js and the lineage must still
 *    hold ZOE's line, or the take is retaken.
 *  - `FIRE:ZOE`: in this round's fight a line ZOE brought into the champion's code must fire on the champion's side at least
 *    once (the arena's per-tick "line:col", the same as "fired: line N" under the champion).
 *    Several visitors may carry the same FIRE rule (`DAN-FIRE:ZOE,EVA-FIRE:ZOE,FIN-FIRE:ZOE`): the first round where her line
 *    fires meets it and the rest play free (`?`); a round without it is retaken only when no later round can still meet it
 *    (21.12 take 1: five good rounds thrown away because her line stayed quiet in DAN's fight).
 *  Parts are separated by `/`, e.g. `MAY+SHIELD/KEEP:ZOE`.
 * The fight itself is still a real fight: a take whose outcome differs from the script is retaken, never edited.
 */
object FilmScript {
    data class Visitor(val tag: String, val win: Boolean, val word: String?, val keep: String? = null, val fire: String? = null, val free: Boolean = false)

    // before [visitors]: an object initialises in order, and parse() below runs at init (20.12 takes3 try 1: null here, the IDE sat idle 30 min)
    private val rule = Regex("^(KEEP|FIRE):([A-Za-z]{1,3})$")
    val visitors: List<Visitor> = parse(System.getProperty("aor.film"))
    @Volatile var round = 0   // 0-based autoplay round, set by DevAutoplay before each round

    val on get() = visitors.isNotEmpty()
    @Volatile var fireMet = false   // set by DevAutoplay once a FIRE rule has been met in this take

    fun current(): Visitor? = visitors.getOrNull(round)?.let { due(it, fireMet) }

    /** A FIRE visitor after the rule has been met is an ordinary free round. */
    fun due(v: Visitor, met: Boolean): Visitor = if (met && v.fire != null) v.copy(win = true, fire = null, free = true) else v

    /** Can a later round still meet this FIRE rule? Only while her line is in the champion's code ([alive]). */
    fun waits(v: Visitor, later: List<Visitor>, alive: Boolean): Boolean = v.fire != null && alive && later.any { it.fire == v.fire }

    fun parse(s: String?): List<Visitor> = s.orEmpty().split(',').map(String::trim).filter(String::isNotEmpty).mapNotNull { e ->
        val m = Regex("^([A-Za-z]{1,3})([+?-])([A-Za-z :/]*)$").find(e) ?: return@mapNotNull null
        var word: String? = null; var keep: String? = null; var fire: String? = null
        for (p in m.groupValues[3].split('/').map { it.trim().uppercase() }.filter(String::isNotEmpty)) {
            val r = rule.find(p)
            when {
                r == null && ':' in p -> return@mapNotNull null   // an unknown rule is a typo, not a word
                r == null -> { if (word != null) return@mapNotNull null; word = p }
                r.groupValues[1] == "KEEP" -> keep = r.groupValues[2]
                else -> fire = r.groupValues[2]
            }
        }
        Visitor(m.groupValues[1].uppercase(), m.groupValues[2] != "-", word, keep, fire, free = m.groupValues[2] == "?")
    }

    /** Would the title with [option] (the champion [champ] plus one changed line) keep every line in [fanKeys] (Lineage keys
     *  of the protected fan's lines)? The same steps the game takes on a title: the first changed line is the visitor's and
     *  stays, dead copies of a condition go ([DeadBranches.prune]). Empty [fanKeys]: the fan has no line to keep, so false. */
    fun keeps(fanKeys: Set<String>, champ: String, option: String): Boolean {
        if (fanKeys.isEmpty()) return false
        val o = option.split("\n"); val c = champ.split("\n")
        val changed = o.indices.firstOrNull { o[it] != c.getOrNull(it) }
        val after = DeadBranches.prune(option, changed).first.split("\n").map(Lineage::key).toSet()
        return fanKeys.all { it in after }
    }

    /** null when the round went as scripted; otherwise why it did not (the take is retaken, never edited).
     *  [kept]: after the round, does the KEEP fan still have a line in bot.js (from the lineage)? null when not checked.
     *  [fired]: ticks in this fight where a FIRE fan's line fired on the champion's side; null when not checked. */
    fun verdict(v: Visitor, pickedText: String, challengerWon: Boolean, kept: Boolean? = null, fired: Int? = null): String? = when {
        !v.free && challengerWon != v.win -> if (v.win) "the visitor lost" else "the visitor won"
        v.word != null && !pickedText.uppercase().contains(v.word) -> "the picked option is not ${v.word} ($pickedText)"
        v.keep != null && kept != true -> "${v.keep}'s line is not in the champion's code after the round"
        v.fire != null && (fired ?: 0) < 1 -> "${v.fire}'s line did not fire for the champion"
        else -> null
    }

    /** 1 = A, 2 = B, null = no option fits a KEEP rule (off script). Wins are the pair's test-fight win rates (null = unknown,
     *  counted as 0). [keepA]/[keepB]: whether that option keeps the KEEP fan's line ([keeps]); ignored without a KEEP rule. */
    fun choose(v: Visitor, winA: Double?, winB: Double?, tagA: String?, tagB: String?, keepA: Boolean = true, keepB: Boolean = true): Int? {
        if (v.keep != null) {
            if (!keepA && !keepB) return null
            if (keepA != keepB) return if (keepA) 1 else 2
        }
        val a = winA ?: 0.0; val b = winB ?: 0.0
        if (a != b) return if ((a > b) == v.win) 1 else 2
        val w = v.word ?: return 1
        return when {
            tagA.orEmpty().uppercase().contains(w) -> if (v.win) 1 else 2
            tagB.orEmpty().uppercase().contains(w) -> if (v.win) 2 else 1
            else -> 1
        }
    }

    /** How many ticks of [ticks] fired one of [lines] (0-based line indices of the champion's code in that fight) on the
     *  champion's side. The arena reports "line:col", 1-based. */
    fun firedOn(lines: Set<Int>, ticks: List<Tick>): Int =
        ticks.count { t -> t.aLine?.substringBefore(':')?.toIntOrNull()?.minus(1)?.let { it in lines } == true }
}
