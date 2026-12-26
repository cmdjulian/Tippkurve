package io.github.cmdjulian.tippkurve.kicktipp

import io.github.cmdjulian.tippkurve.race.parseKickoff

/**
 * What a match in the last round of a tournament is about, or null if the name of the round says it all. Kicktipp
 * calls the round "Finale", but also puts the match for third place into it, which is always played first.
 */
internal fun MatchdayOverview.stageOf(home: String, away: String): String? {
    if (!label.equals("Finale", ignoreCase = true) || matches.size != 2) return null
    // A final with a second leg has the same two teams twice.
    if (matches.flatMap { listOf(it.home, it.away) }.distinct().size != 4) return null
    if (matches.any { parseKickoff(it.kickoff) == null }) return null
    val (first, last) = matches.sortedBy { parseKickoff(it.kickoff) }
    if (first.kickoff == last.kickoff) return null
    return when {
        first.home == home && first.away == away -> "Spiel um Platz 3"
        last.home == home && last.away == away -> "Finale"
        else -> null
    }
}
