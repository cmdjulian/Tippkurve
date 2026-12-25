package io.github.cmdjulian.tippkurve.race

import io.github.cmdjulian.tippkurve.kicktipp.KicktippRepository
import io.github.cmdjulian.tippkurve.kicktipp.MatchResult
import io.github.cmdjulian.tippkurve.kicktipp.MatchdayOverview
import io.github.cmdjulian.tippkurve.kicktipp.Season
import io.github.cmdjulian.tippkurve.kicktipp.TipRule

/** Combines the group's tips from Kicktipp with the goals from OpenLigaDB. */
internal class RaceLoader(private val repository: KicktippRepository, private val openLigaDb: OpenLigaDb = OpenLigaDb()) {
    private data class Key(val community: String, val seasonId: String?, val matchday: Int = 0)

    private val rules = mutableMapOf<Key, List<TipRule>>()
    private val finishedMatchdays = mutableMapOf<Key, RaceMatchday>()

    suspend fun matchday(community: String, season: Season?, overview: MatchdayOverview, fresh: Boolean = false): RaceMatchday {
        val key = Key(community, season?.id, overview.matchday)
        finishedMatchdays[key]?.let { return it }
        val rules = rules.getOrPut(key.copy(matchday = 0)) { repository.tipRules(community, season) }
        val found = findMatches(overview.matches, fresh)
        val day = raceMatchday(overview, rules, found::get)
        // With missing goals it is worth asking again later.
        if (overview.matches.all(MatchResult::finished) && day.matches.all { it.phases != null }) finishedMatchdays[key] = day
        return day
    }

    /** Loads the current state from Kicktipp as well, for a matchday that is being played. */
    suspend fun liveMatchday(community: String, matchday: Int): RaceMatchday =
        matchday(community, null, repository.overview(community, matchday), fresh = true)

    /** Needs one Kicktipp request per matchday the first time. */
    suspend fun season(community: String, season: Season?, matchdays: List<Int>, onProgress: (Int) -> Unit): List<RaceMatchday> =
        matchdays.mapIndexed { index, matchday ->
            onProgress(index)
            finishedMatchdays[Key(community, season?.id, matchday)]
                ?: matchday(community, season, repository.overview(community, matchday, season))
        }

    private suspend fun findMatches(matches: List<MatchResult>, fresh: Boolean): Map<MatchResult, LeagueMatch> {
        val found = mutableMapOf<MatchResult, LeagueMatch>()
        val played = matches.filter { it.score != null || fresh }
        val leagues = played.mapNotNull { parseKickoff(it.kickoff) }.flatMap(::leaguesFor).distinct()
        for (league in leagues) {
            val missing = played.filter { it !in found }
            if (missing.isEmpty()) break
            val candidates = openLigaDb.matches(league, fresh)
            missing.forEach { match -> findMatch(match, candidates)?.let { found[match] = it } }
        }
        return found
    }
}
