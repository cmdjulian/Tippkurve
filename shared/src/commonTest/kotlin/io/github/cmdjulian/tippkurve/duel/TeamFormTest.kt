package io.github.cmdjulian.tippkurve.duel

import io.github.cmdjulian.tippkurve.kicktipp.Score
import io.github.cmdjulian.tippkurve.race.League
import io.github.cmdjulian.tippkurve.race.LeagueMatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class TeamFormTest {
    private fun match(day: Int, home: Int, away: Int, result: Score?, league: String = "bl1") = League(league, 2026) to LeagueMatch(
        kickoff = Instant.parse("2026-12-${day.toString().padStart(2, '0')}T15:30:00Z"),
        home = "Team $home",
        away = "Team $away",
        goals = null,
        finished = result != null,
        homeId = home,
        awayId = away,
        result = result,
    )

    @Test
    fun takesTheLatestResultsOfTheTeam() {
        val matches = listOf(
            match(1, 7, 1, Score(5, 0)),
            match(2, 7, 2, Score(2, 0)),
            match(5, 3, 7, Score(1, 1)),
            match(6, 3, 4, Score(9, 9)),
            match(9, 4, 7, Score(3, 1), league = "dfb"),
            match(12, 7, 5, Score(1, 0)),
            match(14, 6, 7, Score(0, 2)),
            match(20, 7, 8, Score(4, 0)),
            match(16, 7, 9, null),
        )
        val form = teamForm(7, matches, before = Instant.parse("2026-12-20T15:30:00Z"))

        assertEquals(listOf(3, 3, 0, 1, 3), form.map(FormMatch::points))
        assertEquals(listOf("Team 6", "Team 5", "Team 4", "Team 3", "Team 2"), form.map(FormMatch::opponent))
        assertEquals(listOf(false, true, false, false, true), form.map(FormMatch::atHome))
        assertEquals("DFB-Pokal", form[2].competition)
        assertEquals(1 to 3, form[2].goals to form[2].conceded)
    }
}
