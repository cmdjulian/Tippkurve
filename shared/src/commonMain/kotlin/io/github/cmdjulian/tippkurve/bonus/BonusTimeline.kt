package io.github.cmdjulian.tippkurve.bonus

import com.russhwolf.settings.Settings
import io.github.cmdjulian.tippkurve.analytics.PlayerStats
import io.github.cmdjulian.tippkurve.analytics.SeasonStats
import io.github.cmdjulian.tippkurve.kicktipp.BonusQuestion
import io.github.cmdjulian.tippkurve.race.parseKickoff
import io.github.cmdjulian.tippkurve.race.seasonOf

/**
 * Finds out after which matchday a bonus question was decided. Kicktipp does not tell, and even adds the points to all
 * matchdays before.
 */
internal class BonusDates(private val settings: Settings, private val coachChanges: CoachChanges = CoachChanges()) {
    /**
     * By question id, without the questions whose date stays unknown.
     *
     * @param scored the last matchday with points, or null for an archived season
     */
    suspend fun matchdays(community: String, questions: List<BonusQuestion>, scored: Int?, last: Int): Map<String, Int> {
        val found = mutableMapOf<String, Int>()
        questions.forEach { question ->
            val key = "bonusDay.$community.${question.id}".take(MAX_KEY)
            if (question.results.isEmpty()) {
                // From now on, the app sees for itself when the result comes in.
                if (scored != null) settings.putInt(key, OPEN)
                return@forEach
            }
            val known = settings.getIntOrNull(key)
            val matchday = known?.takeIf { it != OPEN }
                ?: matchdayOf(question, last)
                ?: scored?.takeIf { known == OPEN }
            if (matchday != null) {
                found[question.id] = matchday
                if (known != matchday) settings.putInt(key, matchday)
            }
        }
        return found
    }

    private suspend fun matchdayOf(question: BonusQuestion, last: Int): Int? {
        val text = question.question.lowercase()
        return when {
            halfway.containsMatchIn(text) -> last / 2
            coach.containsMatchIn(text) -> {
                val start = parseKickoff(question.deadline) ?: return null
                coachChanges.of(seasonOf(start)).matchdayFor(question.results)
            }
            else -> null
        }
    }

    private companion object {
        const val OPEN = 0
        const val MAX_KEY = 80
        val halfway = Regex("""\b(?:herbst|winter)meister""")
        val coach = Regex("""trainer""")
    }
}

/** Bonus points that came after the matchday at [index]. */
internal class BonusJump(val index: Int, val titles: List<String>, val points: Map<String, Int>)

/** Everybody's points over the season as in the ranking, with bonus points from the matchday on that decided them. */
internal class SeasonCurve(
    val stats: SeasonStats,
    val jumps: List<BonusJump>,
    /** Points for bonus questions that are still open, if they ended like today. Null if there are none. */
    val forecast: Map<String, Int>?,
) {
    val lastIndex: Int = stats.matchdays.lastIndex
    val maximum: Int = stats.players.maxOf { maxOf(at(it, lastIndex), at(it, lastIndex + 1)) }.coerceAtLeast(1)

    /** Before the bonus points that this matchday brought. */
    fun before(player: PlayerStats, index: Int): Int = player.cumulative[index] + bonus(player) { it.index < index }

    /** One index after the last matchday is the forecast. */
    fun at(player: PlayerStats, index: Int): Int = if (index > lastIndex) {
        at(player, lastIndex) + (forecast?.get(player.player.participantId) ?: 0)
    } else {
        player.cumulative[index] + bonus(player) { it.index <= index }
    }

    private fun bonus(player: PlayerStats, filter: (BonusJump) -> Boolean) =
        jumps.filter(filter).sumOf { it.points[player.player.participantId] ?: 0 }
}

/** Questions that are decided by the last matchday, so that no other date is missing. */
private val seasonEnd = Regex("""meister|absteiger|steigt|plätze|platz|toren|torschütze|torjäger|tabelle""")

/** @param matchdays by question id, see [BonusDates] */
internal fun bonusJumps(stats: SeasonStats, questions: List<BonusQuestion>, matchdays: Map<String, Int>): List<BonusJump> {
    val last = stats.matchdays.lastIndex
    val dated = questions.mapNotNull { question ->
        val points = question.answers.filter { it.points != 0 }.associate { it.participantId to it.points }
        if (question.results.isEmpty() || points.isEmpty()) return@mapNotNull null
        val matchday = matchdays[question.id]
        val isKnown = matchday != null || seasonEnd.containsMatchIn(question.question.lowercase())
        val index = if (matchday == null) last else stats.matchdays.indexOfLast { it <= matchday }.coerceAtLeast(0)
        BonusJump(index, listOf(question.question + if (isKnown) "" else " (Zeitpunkt unbekannt)"), points)
    }
    // Whatever the questions do not explain, so that the curves always end like the ranking.
    val rest = stats.players.associate { stat ->
        val id = stat.player.participantId
        id to stat.player.totalPoints - stat.cumulative.last() - dated.sumOf { it.points[id] ?: 0 }
    }.filterValues { it != 0 }
    val all = if (rest.isEmpty()) dated else dated + BonusJump(last, listOf("Weitere Bonuspunkte"), rest)
    return all.groupBy(BonusJump::index).map { (index, jumps) ->
        val ids = jumps.flatMap { it.points.keys }.distinct()
        BonusJump(index, jumps.flatMap(BonusJump::titles), ids.associateWith { id -> jumps.sumOf { it.points[id] ?: 0 } })
    }.sortedBy(BonusJump::index)
}
