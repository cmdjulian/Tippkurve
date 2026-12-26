package io.github.cmdjulian.tippkurve.bonus

import io.github.cmdjulian.tippkurve.kicktipp.createHttpClient
import io.github.cmdjulian.tippkurve.race.similarity
import io.github.cmdjulian.tippkurve.race.text
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/** A club that changed its coach after [matchday]. */
internal data class CoachChange(val matchday: Int, val club: String)

/** Which Bundesliga clubs changed their coach during a season, from the German Wikipedia. */
internal class CoachChanges(private val client: HttpClient = createHttpClient()) {
    /** [season] is the year in which it began. An empty list means that nothing was found. */
    suspend fun of(season: Int): List<CoachChange> = try {
        val body = client.get("https://de.wikipedia.org/w/api.php") {
            parameter("action", "parse")
            parameter("page", "Fußball-Bundesliga $season/${((season + 1) % 100).toString().padStart(2, '0')}")
            parameter("prop", "wikitext")
            parameter("format", "json")
            parameter("formatversion", "2")
        }.bodyAsText()
        parseCoachChanges(Json.parseToJsonElement(body).jsonObject["parse"]?.jsonObject?.text("wikitext").orEmpty())
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyList()
    }
}

private val matchdayCell = Regex("""^(?:\{\{0\}\})?\s*(\d{1,2})$""")

/** Reads the table "Trainerwechsel", whose first two columns are the matchday and the club. */
internal fun parseCoachChanges(wikitext: String): List<CoachChange> {
    val table = wikitext.substringAfter("+ Trainerwechsel", "").substringBefore("\n|}")
    return table.split("\n|-").mapNotNull { row ->
        val cells = row.lines().filter { it.startsWith("|") }
            // Without the attributes of the cell, such as rowspan="2".
            .map { it.drop(1).substringAfter("\"|", it.drop(1)).trim() }
        val matchday = matchdayCell.find(cells.firstOrNull().orEmpty())?.groupValues?.get(1)?.toInt()
        // A second change of the same club shares its cell, so the next one here is the place in the table.
        val club = cells.getOrNull(1)?.takeIf { cell -> cell.count(Char::isLetter) >= 3 }
        if (matchday == null || club == null) null else CoachChange(matchday, club)
    }
}

/** When the first of [clubs] changed its coach. */
internal fun List<CoachChange>.matchdayFor(clubs: List<String>): Int? =
    filter { change -> clubs.any { similarity(it, change.club) >= SAME_CLUB } }.minOfOrNull(CoachChange::matchday)

private const val SAME_CLUB = 0.6
