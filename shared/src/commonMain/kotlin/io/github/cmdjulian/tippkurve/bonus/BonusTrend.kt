package io.github.cmdjulian.tippkurve.bonus

import io.github.cmdjulian.tippkurve.kicktipp.BonusQuestion
import io.github.cmdjulian.tippkurve.kicktipp.LeagueTable
import io.github.cmdjulian.tippkurve.kicktipp.TableTeam

/** How an undecided question would end if the season stopped today. */
internal data class BonusTrend(
    val teams: List<String>,
    /** Correct answers per participant id. Participants whose answers are unknown are missing. */
    val hits: Map<String, Int>,
    /** Null if the group's rules do not say it clearly. */
    val pointsPerHit: Int?,
) {
    fun points(participantId: String): Int? {
        return (hits[participantId] ?: return null) * (pointsPerHit ?: return null)
    }
}

/**
 * Returns null for every question the league table cannot answer. Groups can write their own questions,
 * so an unknown one must lead to no trend rather than to a guess.
 *
 * @param teamCodes Kicktipp's short forms, which it uses for everybody's answers, to full team names
 */
internal fun bonusTrend(question: BonusQuestion, table: LeagueTable?, teamCodes: Map<String, String>): BonusTrend? {
    if (question.results.isNotEmpty() || table == null || table.teams.none { it.played > 0 }) return null
    val names = table.teams.map(TableTeam::name).toSet()
    val answers = question.answers.associate { participant ->
        participant.participantId to participant.answers.map { teamCodes[it] ?: it }
    }
    // The question may be about another competition than the table.
    val known = answers.filterValues { it.isNotEmpty() && names.containsAll(it) }
    if (known.isEmpty()) return null

    val slots = question.answers.maxOf { it.answers.size }
    val teams = teamsFor(question.question, slots, table.teams)?.map(TableTeam::name) ?: return null
    return BonusTrend(
        teams = teams,
        hits = known.mapValues { (_, tips) -> tips.distinct().count { it in teams } },
        pointsPerHit = question.pointsPerAnswer ?: table.bonusPointsPerAnswer,
    )
}

private val positions = Regex("""\b(?:plätze[n]?|platz|ränge[n]?|rang)\s+(\d+)(?:\.?\s*(?:-|–|bis|und)\s*(\d+))?""")
private val topTeams = Regex("""\btop[\s-]?(\d+)\b""")
private val lastPlaces = Regex("""letzte[nr]?\b.*\b(?:platz|plätze[n]?|ränge[n]?|rang)\b|\btabellenletzte|\bschlusslicht""")
private val relegated = Regex("""\babsteiger|\bsteig(?:t|en)\b.*\bab\b|\babsteigen\b""")
private val champion = Regex("""\b(?:deutscher? )?meister(?:in|schaft)?\b|\btabellenführer""")
private val halfwayChampion = Regex("""\b(?:herbst|winter)meister""")

/** Words that make a question about something other than the final table, even if it mentions a place. */
private val otherTopics = Regex("""tor(?:e|en|schütz\w*|jäger\w*)?\b|trainer|spieler|karte|zuschauer|pokal|gruppe|finale|punkte""")

private fun teamsFor(question: String, slots: Int, teams: List<TableTeam>): List<TableTeam>? {
    val text = question.lowercase()
    if (otherTopics.containsMatchIn(text)) return null
    val range = when {
        halfwayChampion.containsMatchIn(text) ->
            // After the first half of the season the table no longer says anything about it.
            if (teams.maxOf(TableTeam::played) <= teams.size - 1) 1..1 else return null

        positions.containsMatchIn(text) -> {
            val (from, to) = positions.find(text)!!.destructured
            from.toInt()..(to.toIntOrNull() ?: from.toInt())
        }

        topTeams.containsMatchIn(text) -> 1..topTeams.find(text)!!.groupValues[1].toInt()

        lastPlaces.containsMatchIn(text) || relegated.containsMatchIn(text) -> teams.size - slots + 1..teams.size

        "vizemeister" in text -> 2..2

        champion.containsMatchIn(text) -> 1..1

        else -> return null
    }
    if (range.isEmpty() || range.first < 1 || range.last > teams.size) return null
    return teams.subList(range.first - 1, range.last)
}
