package io.github.cmdjulian.tippkurve.analytics

import io.github.cmdjulian.tippkurve.kicktipp.SeasonOverview
import io.github.cmdjulian.tippkurve.kicktipp.SeasonPlayer
import kotlin.test.Test
import kotlin.test.assertEquals

class SeasonStatsTest {
    private fun player(id: String, vararg points: Pair<Int, Int>) =
        SeasonPlayer(id, position = 1, name = id, pointsByMatchday = mapOf(*points), bonusPoints = 0, totalPoints = 0)

    @Test
    fun missedMatchdaysCountAsZero() {
        val stats = seasonStats(
            SeasonOverview(listOf(player("a", 1 to 10, 2 to 20, 3 to 6), player("b", 1 to 10, 3 to 8)), null),
        )
        val (a, b) = stats.players

        assertEquals(listOf(1, 2, 3), stats.matchdays)
        assertEquals(12.0, a.average)
        assertEquals(6.0, b.average)
        assertEquals(9.0, stats.groupAverage)
        assertEquals(listOf(10, 30, 36), a.cumulative)
        assertEquals(listOf(10, 10, 18), b.cumulative)
        assertEquals(2, a.matchdayWins)
        assertEquals(2, b.matchdayWins)
        assertEquals(MatchdayPoints(2, 20), a.best)
        assertEquals(MatchdayPoints(2, 0), b.worst)
    }

    @Test
    fun listsTheMatchdaysBehindTheNumbers() {
        val stats = seasonStats(
            SeasonOverview(listOf(player("a", 1 to 10, 2 to 20, 3 to 6), player("b", 1 to 10, 3 to 8)), null),
        )
        assertEquals(listOf(MatchdayPoints(1, 10), MatchdayPoints(2, 20)), stats.players.first().wins)
        assertEquals(listOf("b" to 8, "a" to 6), stats.pointsOn(3).map { (player, points) -> player.name to points })
    }

    @Test
    fun formOnlyLooksAtRecentMatchdays() {
        val stats = seasonStats(
            SeasonOverview(listOf(player("a", 1 to 60, 2 to 1, 3 to 2, 4 to 3, 5 to 4, 6 to 5)), null),
        )
        assertEquals(3.0, stats.players.single().form)
    }

    @Test
    fun ignoresMatchdaysBeforeTheGroupStarted() {
        val stats = seasonStats(
            SeasonOverview(listOf(player("a", 1 to 0, 2 to 10, 3 to 0), player("b", 1 to 0, 2 to 0, 3 to 0)), null),
        )
        assertEquals(listOf(2, 3), stats.matchdays)
        assertEquals(5.0, stats.players.first().average)
    }

    @Test
    fun seasonWithoutMatchdaysHasNoStats() {
        val stats = seasonStats(SeasonOverview(listOf(player("a")), null))
        assertEquals(0.0, stats.players.single().average)
        assertEquals(null, stats.players.single().best)
    }
}
