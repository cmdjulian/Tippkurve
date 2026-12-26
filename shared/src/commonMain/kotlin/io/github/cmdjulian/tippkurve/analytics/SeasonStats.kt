package io.github.cmdjulian.tippkurve.analytics

import io.github.cmdjulian.tippkurve.kicktipp.MatchdayNames
import io.github.cmdjulian.tippkurve.kicktipp.SeasonOverview
import io.github.cmdjulian.tippkurve.kicktipp.SeasonPlayer

internal data class MatchdayPoints(val matchday: Int, val points: Int)

internal data class PlayerStats(
    val player: SeasonPlayer,
    val matchdays: List<MatchdayPoints>,
    /** Running total after each matchday, without bonus points because Kicktipp does not date them. */
    val cumulative: List<Int>,
    val average: Double,
    /** Average of the last [FORM_MATCHDAYS] matchdays. */
    val form: Double,
    /** Matchdays on which nobody scored more. */
    val wins: List<MatchdayPoints>,
) {
    val matchdayWins: Int get() = wins.size
    val best: MatchdayPoints? get() = matchdays.maxByOrNull(MatchdayPoints::points)
    val worst: MatchdayPoints? get() = matchdays.minByOrNull(MatchdayPoints::points)
}

internal data class SeasonStats(
    val matchdays: List<Int>,
    val players: List<PlayerStats>,
    val names: MatchdayNames = MatchdayNames(),
) {
    val groupAverage: Double get() = players.map(PlayerStats::average).averageOrZero()

    /** Everybody's points on one matchday, best first. */
    fun pointsOn(matchday: Int): List<Pair<SeasonPlayer, Int>> {
        val index = matchdays.indexOf(matchday)
        return players.map { it.player to it.matchdays[index].points }.sortedByDescending { it.second }
    }
}

internal const val FORM_MATCHDAYS = 5

internal fun seasonStats(season: SeasonOverview, names: MatchdayNames = MatchdayNames()): SeasonStats {
    val matchdays = season.players.flatMap { it.pointsByMatchday.keys }.distinct().sorted()
        // A group that was created during the season has zeros for everybody until it started.
        .dropWhile { day -> season.players.all { (it.pointsByMatchday[day] ?: 0) == 0 } }
    val bestPoints = matchdays.associateWith { day -> season.players.maxOf { it.pointsByMatchday[day] ?: 0 } }
    val players = season.players.map { player ->
        // Whoever forgot to tip has no entry for the matchday, which still counts as zero points.
        val points = matchdays.map { MatchdayPoints(it, player.pointsByMatchday[it] ?: 0) }
        PlayerStats(
            player = player,
            matchdays = points,
            cumulative = points.runningFold(0) { sum, day -> sum + day.points }.drop(1),
            average = points.map { it.points.toDouble() }.averageOrZero(),
            form = points.takeLast(FORM_MATCHDAYS).map { it.points.toDouble() }.averageOrZero(),
            wins = points.filter { it.points > 0 && it.points == bestPoints[it.matchday] },
        )
    }
    return SeasonStats(matchdays, players, names)
}

private fun List<Double>.averageOrZero(): Double = if (isEmpty()) 0.0 else average()
