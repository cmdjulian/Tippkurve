package io.github.cmdjulian.tippkurve.race

import io.github.cmdjulian.tippkurve.duel.finalResult
import io.github.cmdjulian.tippkurve.kicktipp.Score
import io.github.cmdjulian.tippkurve.kicktipp.createHttpClient
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

internal data class Goal(val minute: Int, val score: Score)

/** [kickoff] is German local time stored as if it were UTC, just like Kicktipp prints it. */
internal data class LeagueMatch(
    val kickoff: Instant,
    val home: String,
    val away: String,
    /** Null if the goals are incomplete or lack their minutes. */
    val goals: List<Goal>?,
    val finished: Boolean,
    val homeId: Int = 0,
    val awayId: Int = 0,
    /** Null as long as there is none. */
    val result: Score? = null,
)

internal data class League(val shortcut: String, val season: Int)

/** Matches and goals from the public, community-run database openligadb.de. */
internal class OpenLigaDb(private val client: HttpClient = createHttpClient()) {
    private class Entry(val matches: List<LeagueMatch>, val loadedAt: Instant)

    private val cache = mutableMapOf<League, Entry>()

    /** Everything about the matches of two teams against each other, or null if the request failed. */
    suspend fun duels(teamId: Int, otherTeamId: Int): String? = try {
        client.get("https://api.openligadb.de/getmatchdata/$teamId/$otherTeamId")
            .takeIf { it.status.isSuccess() }?.bodyAsText()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Unknown leagues and failed requests lead to an empty list. */
    suspend fun matches(league: League, fresh: Boolean = false): List<LeagueMatch> {
        cache[league]?.takeIf { !fresh && Clock.System.now() - it.loadedAt < MAX_AGE }?.let { return it.matches }
        return try {
            val response = client.get("https://api.openligadb.de/getmatchdata/${league.shortcut}/${league.season}")
            // An unknown league stays unknown, but a server error may be gone the next time.
            if (response.status.value >= 500) return cache[league]?.matches.orEmpty()
            val body = if (response.status.isSuccess()) response.bodyAsText() else "[]"
            withContext(Dispatchers.Default) { parseMatches(body) }.also { cache[league] = Entry(it, Clock.System.now()) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            cache[league]?.matches.orEmpty()
        }
    }
}

/** Long enough to look at a whole matchday, but new results appear without a restart. */
private val MAX_AGE = 30.minutes
private const val LAST_POSSIBLE_MINUTE = 135

internal fun parseMatches(json: String): List<LeagueMatch> = Json.parseToJsonElement(json).jsonArray.mapNotNull { element ->
    val match = element.jsonObject
    val kickoff = match.text("matchDateTime")?.let { Instant.parseOrNull(it.removeSuffix("Z") + "Z") } ?: return@mapNotNull null
    val finished = match["matchIsFinished"]?.jsonPrimitive?.booleanOrNull == true
    val results = match["matchResults"]?.jsonArray.orEmpty().mapNotNull { it.score("pointsTeam1", "pointsTeam2") }
    LeagueMatch(
        kickoff = kickoff,
        home = match["team1"]?.jsonObject?.text("teamName").orEmpty(),
        away = match["team2"]?.jsonObject?.text("teamName").orEmpty(),
        goals = goals(match).takeIf { goals ->
            // Volunteers enter the goals, so a missing one shows as a difference to the result.
            goals != null && (!finished || (goals.lastOrNull()?.score ?: Score(0, 0)) in results)
        },
        finished = finished,
        homeId = match["team1"]?.number("teamId") ?: 0,
        awayId = match["team2"]?.number("teamId") ?: 0,
        result = finalResult(match["matchResults"]?.jsonArray.orEmpty())?.first,
    )
}

private fun goals(match: JsonObject): List<Goal>? {
    val goals = match["goals"]?.jsonArray.orEmpty()
        .map { goal ->
            val minute = goal.jsonObject["matchMinute"]?.jsonPrimitive?.intOrNull ?: return null
            Goal(minute, goal.score("scoreTeam1", "scoreTeam2") ?: return null)
        }
        .sortedBy { it.score.home + it.score.away }
    var previous = Goal(0, Score(0, 0))
    return goals.map { goal ->
        val added = goal.score.home - previous.score.home to goal.score.away - previous.score.away
        if ((added != (1 to 0) && added != (0 to 1)) || goal.minute !in previous.minute..LAST_POSSIBLE_MINUTE) return null
        goal.also { previous = it }
    }
}

internal fun JsonObject.text(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull

internal fun JsonElement.number(key: String): Int? = jsonObject[key]?.jsonPrimitive?.intOrNull

internal fun JsonElement.score(home: String, away: String): Score? {
    return Score(
        number(home) ?: return null,
        number(away) ?: return null,
    )
}
