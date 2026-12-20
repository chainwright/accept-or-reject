package live.automateai.aor

/**
 * Dev only, for the film's 4K take (SCRIPT_v9 Production 2): -PaorFilm="AMY-,ZOE+DODGE,BEN-,CAL-,MAY+" scripts the autoplay
 * visitors. Each entry is a tag, then + (pick the option the pair's 5 test fights favour) or - (pick the other), then an optional
 * word the picked option's tag should contain (DODGE) when both options test equally. Without the property autoplay stays random.
 * The fight itself is still a real fight: a take whose outcome differs from the script is retaken, never edited.
 */
object FilmScript {
    data class Visitor(val tag: String, val win: Boolean, val word: String?)

    val visitors: List<Visitor> = parse(System.getProperty("aor.film"))
    @Volatile var round = 0   // 0-based autoplay round, set by DevAutoplay before each round

    val on get() = visitors.isNotEmpty()
    fun current(): Visitor? = visitors.getOrNull(round)

    fun parse(s: String?): List<Visitor> = s.orEmpty().split(',').map(String::trim).filter(String::isNotEmpty).mapNotNull { e ->
        val m = Regex("^([A-Za-z]{1,3})([+-])([A-Za-z ]*)$").find(e) ?: return@mapNotNull null
        Visitor(m.groupValues[1].uppercase(), m.groupValues[2] == "+", m.groupValues[3].trim().uppercase().ifEmpty { null })
    }

    /** null when the round went as scripted; otherwise why it did not (the take is retaken, never edited). */
    fun verdict(v: Visitor, pickedText: String, challengerWon: Boolean): String? = when {
        challengerWon != v.win -> if (v.win) "the visitor lost" else "the visitor won"
        v.word != null && !pickedText.uppercase().contains(v.word) -> "the picked option is not ${v.word} ($pickedText)"
        else -> null
    }

    /** 1 = A, 2 = B. Wins are the pair's test-fight win rates (null = unknown, counted as 0). */
    fun choose(v: Visitor, winA: Double?, winB: Double?, tagA: String?, tagB: String?): Int {
        val a = winA ?: 0.0; val b = winB ?: 0.0
        if (a != b) return if ((a > b) == v.win) 1 else 2
        val w = v.word ?: return 1
        return when {
            tagA.orEmpty().uppercase().contains(w) -> if (v.win) 1 else 2
            tagB.orEmpty().uppercase().contains(w) -> if (v.win) 2 else 1
            else -> 1
        }
    }
}
