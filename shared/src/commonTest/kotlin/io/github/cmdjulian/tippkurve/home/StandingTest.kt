package io.github.cmdjulian.tippkurve.home

import io.github.cmdjulian.tippkurve.kicktipp.MatchdayOverview
import io.github.cmdjulian.tippkurve.kicktipp.RankingRow
import io.github.cmdjulian.tippkurve.kicktipp.SeasonOverview
import io.github.cmdjulian.tippkurve.kicktipp.SeasonPlayer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StandingTest {
    private val oldMatchday = MatchdayOverview(
        matchday = 7,
        label = "7. Spieltag",
        lastMatchday = 34,
        matches = emptyList(),
        ranking = listOf(RankingRow("1", 2, 0, "Anna", 6, 0, 68, emptyList())),
        teamCodes = emptyMap(),
    )
    private val season = SeasonOverview(listOf(SeasonPlayer("1", 1, "Anna", emptyMap(), 4, 153)), null)
    private val anna = Participant("1", "Anna")

    @Test
    fun doesNotDependOnTheMatchdayOnScreen() {
        val state = HomeState(participant = anna, overview = oldMatchday, seasonOverview = season)
        assertEquals(Standing("Anna", 1, 153), state.standing)
    }

    @Test
    fun usesTheMatchdayUntilTheSeasonIsLoaded() {
        assertEquals(Standing("Anna", 2, 68), HomeState(participant = anna, overview = oldMatchday).standing)
        assertNull(HomeState(overview = oldMatchday, seasonOverview = season).standing)
    }
}
