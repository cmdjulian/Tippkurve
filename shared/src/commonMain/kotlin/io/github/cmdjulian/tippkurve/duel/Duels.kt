package io.github.cmdjulian.tippkurve.duel

import com.russhwolf.settings.Settings
import io.github.cmdjulian.tippkurve.home.germanTime
import io.github.cmdjulian.tippkurve.kicktipp.MatchResult
import io.github.cmdjulian.tippkurve.kicktipp.Score
import io.github.cmdjulian.tippkurve.race.LeagueMatch
import io.github.cmdjulian.tippkurve.race.OpenLigaDb
import io.github.cmdjulian.tippkurve.race.findMatch
import io.github.cmdjulian.tippkurve.race.findPairing
import io.github.cmdjulian.tippkurve.race.leaguesFor
import io.github.cmdjulian.tippkurve.race.number
import io.github.cmdjulian.tippkurve.race.parseKickoff
import io.github.cmdjulian.tippkurve.race.score
import io.github.cmdjulian.tippkurve.race.text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** How a match was decided, if it took longer than 90 minutes. */
internal enum class Decision(val label: String) { Regular(""), ExtraTime("n. V."), Penalties("i. E.") }

/** A finished match between two teams. [kickoff] is German local time stored as if it were UTC. */
internal data class Duel(
    val kickoff: Instant,
    val homeId: Int,
    val score: Score,
    val decision: Decision,
    /** Such as "bl1". */
    val league: String,
    /** The year in which the season began. */
    val season: Int,
    /** Null outside of a league. */
    val matchday: Int?,
) {
    val competition: String get() = competitionOf(league)?.second.orEmpty()
}

/** [next] is the next match of the two teams, as far as it is known already. */
internal data class DuelRecord(val duels: List<Duel>, val next: Instant?)

/** Earlier matches, newest first. [homeId] is the home team of the match they were loaded for. */
internal data class DuelHistory(val homeId: Int, val duels: List<Duel>) {
    fun isSameGround(duel: Duel) = duel.homeId == homeId

    /** The goals in the order of the match that this belongs to. */
    private fun difference(duel: Duel) = (duel.score.home - duel.score.away) * if (isSameGround(duel)) 1 else -1

    val wins: Int get() = duels.count { difference(it) > 0 }
    val draws: Int get() = duels.count { difference(it) == 0 }
    val losses: Int get() = duels.count { difference(it) < 0 }
}

/** Anybody can add leagues to OpenLigaDB, and many are copies or tests, so only names of real competitions count. */
private val competitions = listOf(
    "bl1" to "Bundesliga",
    "bl2" to "2. Bundesliga",
    "bl3" to "3. Liga",
    "dfb" to "DFB-Pokal",
    "rel" to "Relegation",
    "uecl" to "Conference League",
    "ucl" to "Champions League",
    "cl" to "Champions League",
    "uel" to "Europa League",
    "el" to "Europa League",
    "epl" to "Premier League",
    "pl" to "Premier League",
    "ch1" to "Super League",
    "wm" to "WM",
    "em" to "EM",
    "unl" to "Nations League",
    "nl" to "Nations League",
)
private val yearSuffix = Regex("""[-_]?(\d{2}|\d{4})?""")

internal fun competitionOf(shortcut: String): Pair<String, String>? = competitions.find { (prefix, _) ->
    shortcut.startsWith(prefix, ignoreCase = true) && yearSuffix.matches(shortcut.drop(prefix.length))
}

private val matchdayPattern = Regex("""^(\d+)\. Spieltag$""")

internal fun parseDuels(json: String, germanNow: Instant): DuelRecord {
    val matches = Json.parseToJsonElement(json).jsonArray.mapNotNull { element ->
        val match = element.jsonObject
        val league = match.text("leagueShortcut")?.takeIf { competitionOf(it) != null } ?: return@mapNotNull null
        val kickoff = match.text("matchDateTime")?.let { Instant.parseOrNull(it.removeSuffix("Z") + "Z") }
            ?: return@mapNotNull null
        Triple(match, league, kickoff)
    }
    val duels = matches.mapNotNull { (match, league, kickoff) ->
        if (match["matchIsFinished"]?.jsonPrimitive?.booleanOrNull != true) return@mapNotNull null
        val (score, decision) = finalResult(match["matchResults"]?.jsonArray.orEmpty()) ?: return@mapNotNull null
        Duel(
            kickoff = kickoff,
            homeId = match["team1"]?.number("teamId") ?: return@mapNotNull null,
            score = score,
            decision = decision,
            league = league,
            season = match.number("leagueSeason") ?: return@mapNotNull null,
            matchday = match["group"]?.jsonObject?.text("groupName")?.let(matchdayPattern::find)?.groupValues?.get(1)?.toInt(),
        )
    }
    return DuelRecord(
        // The same match can be part of several copies of a league. The original has the shortest name.
        duels = duels.sortedBy { it.league.length }.distinctBy { it.kickoff.toString().substringBefore('T') }
            .sortedByDescending(Duel::kickoff),
        // Some old matches were never completed, so they are no reason to ask again.
        next = matches.filter { (match, _, kickoff) ->
            match["matchIsFinished"]?.jsonPrimitive?.booleanOrNull != true && kickoff > germanNow - 2.days
        }.minOfOrNull { (_, _, kickoff) -> kickoff },
    )
}

internal fun finalResult(results: List<JsonElement>): Pair<Score, Decision>? {
    val candidates = results.mapNotNull { result ->
        val name = result.jsonObject.text("resultName").orEmpty()
        val type = result.number("resultTypeID")
        val decision = when {
            type == 1 || "halbzeit" in name.lowercase() -> return@mapNotNull null
            "elfmeter" in name.lowercase() -> Decision.Penalties
            "verlängerung" in name.lowercase() -> Decision.ExtraTime
            else -> Decision.Regular
        }
        result.score("pointsTeam1", "pointsTeam2")?.let { it to decision }
    }
    return candidates.maxByOrNull { (_, decision) -> decision }
}

/** One line per match, because the settings on a desktop only take short values. */
internal fun DuelRecord.encode(): String = duels.take(MAX_DUELS).joinToString("\n", prefix = "${next?.epochSeconds ?: ""}\n") {
    listOf(
        it.kickoff.epochSeconds,
        it.homeId,
        it.score.home,
        it.score.away,
        it.decision.ordinal,
        it.league,
        it.season,
        it.matchday ?: "",
    ).joinToString("|")
}

internal fun decodeDuels(text: String): DuelRecord? = try {
    val lines = text.split('\n')
    DuelRecord(
        next = lines.first().toLongOrNull()?.let(Instant::fromEpochSeconds),
        duels = lines.drop(1).filter(String::isNotEmpty).map { line ->
            val parts = line.split('|')
            Duel(
                kickoff = Instant.fromEpochSeconds(parts[0].toLong()),
                homeId = parts[1].toInt(),
                score = Score(parts[2].toInt(), parts[3].toInt()),
                decision = Decision.entries[parts[4].toInt()],
                league = parts[5],
                season = parts[6].toInt(),
                matchday = parts[7].toIntOrNull(),
            )
        },
    )
} catch (_: IllegalArgumentException) {
    null
} catch (_: IndexOutOfBoundsException) {
    null
}

private const val MAX_DUELS = 120

/**
 * Loads earlier matches of the same two teams. Results never change, so they stay on the device. The app only asks
 * again once the two teams have played another match, or after a month in case a new one was scheduled.
 */
internal class DuelLoader(
    private val settings: Settings,
    private val openLigaDb: OpenLigaDb,
    private val germanNow: () -> Instant = { germanTime(Clock.System.now()) },
) {
    /** The matches before [match], or null if they are not available. */
    suspend fun history(match: MatchResult): DuelHistory? {
        val kickoff = parseKickoff(match.kickoff) ?: return null
        val (home, away) = teams(match) ?: return null
        val record = record(home, away) ?: return null
        return DuelHistory(home, record.duels.filter { it.kickoff < kickoff - 12.hours })
    }

    /** The ids of both teams, or null if the match is unknown. */
    suspend fun teams(match: MatchResult): Pair<Int, Int>? {
        val home = settings.getIntOrNull(teamKey(match.home))
        val away = settings.getIntOrNull(teamKey(match.away))
        if (home != null && away != null) return home to away
        return findTeams(match, parseKickoff(match.kickoff) ?: return null)
    }

    private suspend fun findTeams(match: MatchResult, kickoff: Instant): Pair<Int, Int>? {
        var found: LeagueMatch? = null
        for (league in leaguesFor(kickoff)) {
            val candidates = openLigaDb.matches(league)
            found = findMatch(match, candidates) ?: findPairing(match, candidates)
            if (found != null) break
        }
        if (found == null || found.homeId == 0 || found.awayId == 0) return null
        settings.putInt(teamKey(match.home), found.homeId)
        settings.putInt(teamKey(match.away), found.awayId)
        return found.homeId to found.awayId
    }

    private suspend fun record(home: Int, away: Int): DuelRecord? {
        val key = "duels.${minOf(home, away)}-${maxOf(home, away)}"
        val now = germanNow()
        val stored = settings.getStringOrNull(key)?.let(::decodeDuels)
        val loadedAt = Instant.fromEpochSeconds(settings.getLong("$key.time", 0))
        val isCurrent = now - loadedAt < 30.days && (stored?.next == null || now < stored.next + 3.hours)
        if (stored != null && isCurrent) return stored
        val json = openLigaDb.duels(home, away) ?: return stored
        return try {
            withContext(Dispatchers.Default) { parseDuels(json, now) }.also {
                settings.putString(key, it.encode())
                settings.putLong("$key.time", now.epochSeconds)
            }
        } catch (_: IllegalArgumentException) {
            stored // Also covers answers that are not JSON.
        }
    }

    private fun teamKey(name: String) = "team.${name.take(60)}"
}
