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
        assertEquals(listOf("#4 challenged", "#3 MAY standoff", "#2 JUN TOOK THE TITLE", "#1 challenged"), Journal.ticker(log))
    @Test fun everyTagIsTaken() = assertEquals(mapOf("2" to "JUN", "3" to "MAY"), Journal.names(log))
    @Test fun todayCountsOnlyTodaysFightsAndTitles() {
        val utc = java.time.ZoneId.of("UTC"); val now = java.time.Instant.parse("2026-12-09T15:00:00Z")
        val day = listOf(
            "2026-12-08T23:59:00Z visitor=1 pick=A winner=challenger reason=ko",
            "2026-12-09T10:00:00Z visitor=2 pick=B winner=champion reason=ko",
            "2026-12-09T10:01:00Z visitor=2 name=JUN tagged",
            "2026-12-09T11:00:00Z visitor=3 pick=A winner=challenger reason=ko",
            "garbage winner=challenger")
        assertEquals(2 to 1, Journal.today(day, utc, now))
    }

    @Test fun aFightJustBeforeMidnightKeepsItsDayOnTheCard() {
        // r10 F-9: fought at 23:59:47 booth time, card drawn after midnight: the date and "TITLE #2" are the fight's
        val zone = java.time.ZoneId.of("America/Chicago")
        val at = java.time.Instant.parse("2026-12-19T05:59:47Z")   // 23:59:47 on 18 Dec in Chicago
        val lines = listOf("2026-12-18T20:00:00Z visitor=1 pick=A winner=challenger reason=ko", "$at visitor=2 pick=B winner=challenger reason=ko")
        assertEquals(2 to 2, Journal.today(lines, zone, at))
        assertEquals(0 to 0, Journal.today(lines, zone, at.plusSeconds(60)))   // what the card got before: the next day
        val o = Outcome(2, "IVY", "B", "Attack.", "me.near ? 'attack' :", "won", 0, 50, "KAI", 0, 0, "7.0", titleToday = 2, today = 2,
            foughtOn = at.atZone(zone).toLocalDate())
        assertEquals(true, o.cardUrl().contains("d=261218"))
        assertEquals(true, o.cardUrl().contains("t=2"))
    }
}
