package io.github.cmdjulian.tippkurve.duel

import io.github.cmdjulian.tippkurve.kicktipp.MatchResult
import io.github.cmdjulian.tippkurve.race.League
import io.github.cmdjulian.tippkurve.race.LeagueMatch
import io.github.cmdjulian.tippkurve.race.OpenLigaDb
import io.github.cmdjulian.tippkurve.race.leaguesFor
import io.github.cmdjulian.tippkurve.race.parseKickoff
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** A recent match from the view of one team. */
internal data class FormMatch(val kickoff: Instant, val opponent: String, val atHome: Boolean, val goals: Int, val conceded: Int, val competition: String) {
    val points: Int get() = if (goals > conceded) {
        3
    } else if (goals == conceded) {
        1
    } else {
        0
    }
}

internal data class MatchForm(val home: List<FormMatch>, val away: List<FormMatch>)

private const val FORM_LENGTH = 5
private val cups = setOf("dfb", "ucl", "uel", "uecl")

/** The latest results of both teams before a match, in all competitions that are available. */
internal class FormLoader(private val openLigaDb: OpenLigaDb, private val duelLoader: DuelLoader) {
    suspend fun form(match: MatchResult): MatchForm? {
        val kickoff = parseKickoff(match.kickoff) ?: return null
        val (home, away) = duelLoader.teams(match) ?: return null
        val missing = mutableSetOf(home, away)
        val played = mutableListOf<Pair<League, LeagueMatch>>()

        suspend fun load(league: League): Set<Int> {
            val matches = openLigaDb.matches(league)
            played += matches.map { league to it }
            return matches.flatMap { listOf(it.homeId, it.awayId) }.toSet()
        }

        fun form(team: Int) = teamForm(team, played, kickoff)

        val leagues = leaguesFor(kickoff)
        val (cupLeagues, others) = leagues.partition { league -> cups.any { league.shortcut.startsWith(it) } }
        val found = mutableListOf<League>()
        for (league in others) {
            if (missing.isEmpty()) break
            if (missing.removeAll(load(league))) found += league
        }
        val isTournament = found.any { it.shortcut.startsWith("wm") || it.shortcut.startsWith("em") }
        if (!isTournament) cupLeagues.forEach { load(it) }
        // At the start of a season the last one still says the most.
        if (!isTournament && minOf(form(home).size, form(away).size) < FORM_LENGTH) {
            found.forEach { load(it.copy(season = it.season - 1)) }
        }
        return MatchForm(form(home), form(away)).takeIf { it.home.isNotEmpty() || it.away.isNotEmpty() }
    }
}

/** Newest first. */
internal fun teamForm(team: Int, matches: List<Pair<League, LeagueMatch>>, before: Instant): List<FormMatch> = matches
    .filter { (_, match) -> match.finished && match.kickoff < before - 1.hours && (match.homeId == team || match.awayId == team) }
    .mapNotNull { (league, match) ->
        val result = match.result ?: return@mapNotNull null
        val atHome = match.homeId == team
        FormMatch(
            kickoff = match.kickoff,
            opponent = if (atHome) match.away else match.home,
            atHome = atHome,
            goals = if (atHome) result.home else result.away,
            conceded = if (atHome) result.away else result.home,
            competition = competitionOf(league.shortcut)?.second.orEmpty(),
        )
    }
    .distinctBy { it.kickoff.toString().substringBefore('T') }
    .sortedByDescending(FormMatch::kickoff)
    .take(FORM_LENGTH)
