package io.github.cmdjulian.tippkurve.league

import io.github.cmdjulian.tippkurve.race.parseKickoff
import kotlin.time.Instant

private const val DAY = 24 * 60 * 60L
private val weekdays = listOf("Montag", "Dienstag", "Mittwoch", "Donnerstag", "Freitag", "Samstag", "Sonntag")

/** All matches that start at the same time. [time] is empty if it is not fixed yet. */
internal data class FixtureTime(val time: String, val fixtures: List<Fixture>)

internal data class FixtureDate(val title: String, val times: List<FixtureTime>)

/** The matches by day and kick-off, earliest first. [now] is German local time, like all times on Kicktipp. */
internal fun fixtureDates(fixtures: List<Fixture>, now: Instant): List<FixtureDate> {
    val (dated, undated) = fixtures.map { parseKickoff(it.match.kickoff) to it }.partition { it.first != null }
    val dates = dated.mapNotNull { (kickoff, fixture) -> kickoff?.let { it to fixture } }
        .sortedBy { it.first }
        .groupBy { it.first.epochSeconds.floorDiv(DAY) }
        .map { (day, onDay) ->
            FixtureDate(
                title = dateTitle(onDay.first().first, day - now.epochSeconds.floorDiv(DAY)),
                times = onDay.groupBy { it.first }.map { (time, matches) ->
                    FixtureTime("${time.toString().substring(11, 16)} Uhr", matches.map { it.second })
                },
            )
        }
    return if (undated.isEmpty()) dates else dates + FixtureDate("Termin offen", listOf(FixtureTime("", undated.map { it.second })))
}

/** Until when the match can be tipped, as long as that matters and differs from the kick-off. */
internal val Fixture.deadlineNote: String?
    get() {
        if (deadline == null || match.score != null || match.finished) return null
        val isSameDay = deadline.substringBefore(' ') == match.kickoff.substringBefore(' ')
        return "Tippschluss ${if (isSameDay) deadline.substringAfter(' ') else deadline} Uhr"
    }

private fun dateTitle(date: Instant, daysAhead: Long): String {
    val (year, month, day) = date.toString().substringBefore('T').split('-')
    val name = when (daysAhead) {
        -1L -> "Gestern"

        0L -> "Heute"

        1L -> "Morgen"

        // The first day of the epoch was a Thursday.
        else -> weekdays[(date.epochSeconds.floorDiv(DAY) + 3).mod(7)]
    }
    return "$name, $day.$month.$year"
}
