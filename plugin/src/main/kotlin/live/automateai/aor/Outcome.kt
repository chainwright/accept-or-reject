package live.automateai.aor

/**
 * One fight's outcome. Every line on the 6-s result screen (the champion card, the visitor's "YOUR PICK" card, its QR and
 * caption, the header sub-lines) and on the next ready screen (the champion's reign line, the corner card) is built from
 * this one record (review r7: the header said "HOLDS · NEW TITLE" and "0 DEFENDED" next to a card that said "DEFENDS ×1").
 *
 * [kind] is "won" (the visitor took the title), "lost" or "standoff" (the champion keeps it; a standoff is booked as a
 * defence, as the tiredness rule counts it). [reign] is the title holder's defences after this fight (0 after a new title).
 */
class Outcome(
    val visitor: Int, var tag: String, val letter: String, val why: String, pickLine: String, val kind: String,
    val champHp: Int, val challHp: Int, val rival: String, val reign: Int, val tired: Int, val secs: String,
    holderLine: String = "", holderWhy: String = "",
    /** where the pair came from (LIVE / CACHED / AUTO): an AUTO card must not say Junie wrote it */
    val source: String = "LIVE",
    /** how many times the visitor's own line fired in the fight, from the arena trace (review r8: the fan's own number on the card) */
    val fired: Int = -1,
    /** this visitor's number today and, for a new title, which title of the day it is (Journal.today) */
    val today: Int = -1, val titleToday: Int = -1,
    /** the title holders before this fight, oldest first, the starter included: a new title's card shows the line of champions */
    val holdersBefore: List<String> = emptyList(),
    /** 20 bits as 5 hex digits: in which twentieth of the fight the visitor's line fired (the card's proof strip); "" = none */
    val strip: String = "",
    /** the old champion's line the visitor's line replaced on a new title ("" for an insert or a defence): the left card strikes it */
    replaced: String = "",
    /** READ THE CHAMP: the picked option's tag with the champion's name, "WHEN KAI SWINGS: YOU SHIELD" ("" without a habit) */
    val habitTag: String = "",
    /** the booth's day of the fight itself, for the card's date (r10 F-9) */
    val foughtOn: java.time.LocalDate = java.time.LocalDate.now(),
) {
    companion object {
        /** beside the champion's name: "AMY  DOUBLE KO · STILL CHAMP". The header line has room for ~26 characters beside a
         *  3-letter name before the fight clock ("…KEEPS THE TITLE" was cut to "KEEPS THE TIT…"); the phone card, with room,
         *  says "DOUBLE KO · AMY KEEPS THE TITLE". */
        const val DOUBLE_KO = "DOUBLE KO · STILL CHAMP"
        /** [hits] = for each tick, did the visitor's line fire. The fight is cut into 20 equal parts; a part is lit if it fired once. */
        fun strip(hits: List<Boolean>): String {
            if (hits.isEmpty()) return ""
            var bits = 0
            for (k in 0 until 20) { val from = k * hits.size / 20; val to = maxOf(from + 1, (k + 1) * hits.size / 20)
                if ((from until minOf(to, hits.size)).any { hits[it] }) bits = bits or (1 shl (19 - k)) }
            return "%05x".format(bits)
        }
    }

    /** The visitor's own line of code, comment dropped. */
    val pick = pickLine.substringBefore("//").trim()
    private val holderCode = holderLine.substringBefore("//").trim()
    private val holderSentence = holderWhy.trim()
    private val replacedCode = replaced.substringBefore("//").trim()
    val won get() = kind == "won"
    /** both bots at 0 hp: the arena gives the tie to the champion (arena.js, reason "ko"). Review r9 (hound S6 / C1): the screen
     *  said "AMY DEFENDS ×1 · beat DOT 0 – 0" and the card "AMY HELD ON" over two empty bars. */
    val doubleKo get() = kind == "lost" && champHp <= 0 && challHp <= 0
    /** review r8: on a loss the card's big number is the damage the visitor's line dealt. The champion started this fight at
     *  150 − tired(defences before it); [reign] already counts this defence. -1 when it does not apply. */
    val dealt get() = if (kind == "lost") (150 - Engine.tired(reign - 1) - champHp).coerceAtLeast(0) else -1
    /** Who holds the title after this fight. */
    val holder get() = if (won) tag else rival

    /** Left: the title holder's card. */
    fun championCard(): ArenaPanel.ResultCard = when (kind) {
        // review r8 ADV-01-7: the right card already shows the visitor's line; the left one tells the title's story,
        // the old champion's line struck out (the right card holds the line that replaced it) and the line of champions
        "won" -> ArenaPanel.ResultCard(tag, "TOOK THE TITLE", replacedCode, if (replacedCode.isEmpty()) why else "Out: $rival's line. In: $why",
            "${lineage()} · $challHp – $champHp · $secs s", struck = true)
        "standoff" -> ArenaPanel.ResultCard(rival, "HOLDS", holderCode, holderSentence, "vs $tag · $champHp – $challHp · $secs s")
        else -> if (doubleKo) ArenaPanel.ResultCard(rival, DOUBLE_KO, holderCode, holderSentence, "vs $tag · $champHp – $challHp · $secs s")
            else ArenaPanel.ResultCard(rival, "DEFENDS ×$reign", holderCode, holderSentence, "beat $tag · $champHp – $challHp · $secs s")
    }

    /** "KAI → DOT → RAY": the last three holders before this title and the new one; "beat KAI" when there is no history. */
    fun lineage(): String {
        val before = holdersBefore.ifEmpty { listOf(rival) }.let { if (it.last() != rival) it + rival else it }
        return if (before.size <= 1) "beat $rival" else (before.takeLast(3) + tag).joinToString(" → ")
    }

    /** Right: the visitor's own card, the one their QR opens. */
    /** ADV-01-7: on a defence or a standoff the visitor's line did not go into the code, so it is struck out. */
    fun pickCard(): ArenaPanel.PickCard = ArenaPanel.PickCard(tag, verdict(), letter, (if (won) "beat " else "vs ") + rival, pick, "$challHp – $champHp · $secs s", struck = !won,
        label = HabitCopy.label(letter, habitTag.ifBlank { null }), lesson = lesson.ifBlank { null })

    /** r10b: set by Game on a loss when the other change won most of its tests (HabitCopy.lesson) */
    var lesson = ""
    /** the same, 3 characters for the phone card (HabitCopy.lessonCode) */
    var lessonCode = ""

    fun verdict() = when (kind) { "won" -> "WON"; "standoff" -> "STANDOFF"; else -> if (doubleKo) "DOUBLE KO" else "CHALLENGED" }

    fun caption() = "$tag · TAKE YOUR CARD"

    /** The QR payload: the visitor's card (tag, their pick, the outcome for them). */
    /** the title's commit in the booth's git (short hash), once BoothGit has made it; empty on a defence or with no git */
    var commit = ""
    fun cardUrl() = Qr.card(visitor, tag, letter, why, pick, kind, champHp, challHp, rival, source, fired, today = today, titleToday = if (won) titleToday else -1, dealt = dealt, lasted = secs, commit = commit, strip = strip, read = HabitCopy.code(habitTag), lesson = lessonCode, date =
        foughtOn.format(java.time.format.DateTimeFormatter.ofPattern("yyMMdd")))

    /** Result screen header sub-lines (champion side, challenger side); the winning side's is drawn big. */
    fun headerSubs(): Pair<String, String> = when (kind) {
        "won" -> "LOST THE TITLE" to "WINNER"
        "standoff" -> "HOLDS · DEFENDED ×$reign" to "\"$why\""
        else -> (if (doubleKo) DOUBLE_KO else "WINNER · DEFENDS ×$reign") to "\"$why\""
    }
    /** 1: the champion side won (or held), 2: the challenger side took the title. */
    val winnerSide get() = if (won) 2 else 1

    /** The next ready screen's line under the champion's name. */
    fun readyLine() = if (won) "NEW TITLE" else "DEFENDED ×$reign · TIRED −$tired HP"
}
