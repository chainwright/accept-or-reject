package live.automateai.aor

import org.junit.Assert.assertEquals
import org.junit.Test

class JournalTest {
    private val log = """
        t visitor=1 pick=B source=CACHED matters=true winner=champion reason=ko hp=10/0 ticks=70
        t visitor=2 pick=B source=LIVE matters=true winner=challenger reason=ko hp=0/20 ticks=74
        t visitor=2 name=JUN crowned
        t visitor=3 pick=A source=LIVE matters=true winner=champion reason=standoff hp=148/148 ticks=101
        t visitor=3 name=MAY tagged
        t visitor=4 pick=A source=AUTO matters=true winner=champion reason=ko hp=2/0 ticks=74
    """.trimIndent().lines()

    @Test fun roundsCountOnlyFights() = assertEquals(4, Journal.rounds(log))
    @Test fun reignCountsDefencesSinceTheLastTitleChange() = assertEquals(2, Journal.reign(log))
    @Test fun newChampionHasNoDefences() = assertEquals(0, Journal.reign(log.take(3)))
    @Test fun emptyLog() { assertEquals(0, Journal.reign(emptyList())); assertEquals(0, Journal.rounds(emptyList())) }
    @Test fun tickerNewestFirstWithNames() =
        assertEquals(listOf("#4 lost", "#3 MAY standoff", "#2 JUN TOOK THE TITLE", "#1 lost"), Journal.ticker(log))
    @Test fun everyTagIsTaken() = assertEquals(mapOf("2" to "JUN", "3" to "MAY"), Journal.names(log))
}
