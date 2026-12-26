package io.github.cmdjulian.tippkurve.duel

import com.russhwolf.settings.Settings
import io.github.cmdjulian.tippkurve.home.HomeState
import io.github.cmdjulian.tippkurve.home.germanTime
import io.github.cmdjulian.tippkurve.kicktipp.KicktippRepository
import io.github.cmdjulian.tippkurve.kicktipp.MatchResult
import io.github.cmdjulian.tippkurve.kicktipp.RankedTip
import io.github.cmdjulian.tippkurve.kicktipp.Score
import io.github.cmdjulian.tippkurve.kicktipp.Season
import io.github.cmdjulian.tippkurve.race.parseKickoff
import io.github.cmdjulian.tippkurve.race.seasonOf
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

/** Finds what the user predicted for earlier matches, and stores it because it cannot change anymore. */
internal class DuelTips(private val repository: KicktippRepository, private val settings: Settings) {
    /** Null if the group did not predict this match, or if the app does not know who the user is. */
    suspend fun tip(state: HomeState, match: MatchResult, history: DuelHistory, duel: Duel): RankedTip? {
        val community = state.community ?: return null
        val me = state.participant ?: return null
        val matchday = duel.matchday ?: return null
        val key = "duelTip.${me.id}.${duel.kickoff.epochSeconds}.${duel.homeId}"
        settings.getStringOrNull(key)?.let { return decode(it) }

        val archived = state.archivedSeasons.find { it.startYear == duel.season }
        if (archived == null && duel.season != seasonOf(germanTime(Clock.System.now()))) return null
        val overview = repository.overview(community.slug, matchday, archived)

        val (home, away) = if (history.isSameGround(duel)) match.home to match.away else match.away to match.home
        val index = overview.matches.indexOfFirst { 
            it.home == home && it.away == away && it.finished &&
                parseKickoff(it.kickoff)?.let { kickoff -> (kickoff - duel.kickoff).absoluteValue < 2.days } == true
        }
        val row = overview.ranking.find { it.participantId == me.id || (archived != null && it.name == me.name) }
        val tip = row?.tips?.getOrNull(index) ?: return null
        settings.putString(key, "${tip.tip ?: ""}|${tip.points}")
        return tip
    }

    private fun decode(text: String): RankedTip? {
        val (tip, points) = text.split('|').takeIf { it.size == 2 } ?: return null
        val goals = tip.split(':').mapNotNull(String::toIntOrNull)
        return RankedTip(if (goals.size == 2) Score(goals[0], goals[1]) else null, points.toIntOrNull() ?: return null)
    }
}

/** Only for leagues such as "Bundesliga 2025/26". A tournament like "Weltmeisterschaft 2026" has no matchdays to look into. */
internal val Season.startYear: Int? get() = Regex("""\b(20\d{2})/\d{2}""").find(name)?.groupValues?.get(1)?.toInt()
