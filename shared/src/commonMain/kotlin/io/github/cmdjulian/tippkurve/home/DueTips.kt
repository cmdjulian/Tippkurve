package io.github.cmdjulian.tippkurve.home

import io.github.cmdjulian.tippkurve.kicktipp.OwnTip
import io.github.cmdjulian.tippkurve.kicktipp.OwnTips
import io.github.cmdjulian.tippkurve.race.parseKickoff
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

private val reminderPeriod = 24.hours

/** The missing tips of one matchday. [start] is the first kick-off among them, in German time like on Kicktipp. */
internal data class MissingTips(val matchday: Int, val tips: List<OwnTip>, val start: Instant) {
    val kickoff: String get() = tips.first { parseKickoff(it.kickoff) == start }.kickoff

    /** Tips only count as open shortly before the matchday, because nobody needs to hurry before that. */
    fun isDue(germanNow: Instant): Boolean = start - germanNow <= reminderPeriod
}

/** The matchday whose missing tips are needed first, which is not always the lowest one if a match was postponed. */
internal fun nextMissingTips(matchdays: List<OwnTips>): MissingTips? = matchdays.mapNotNull { matchday ->
    val open = matchday.tips.filter(OwnTip::isOpen)
    open.mapNotNull { parseKickoff(it.kickoff) }.minOrNull()?.let { MissingTips(matchday.matchday, open, it) }
}.minByOrNull(MissingTips::start)

/** German local time stored as if it were UTC, to compare it with the kick-off times on Kicktipp. */
internal fun germanTime(now: Instant): Instant {
    val year = now.toString().substringBefore('-')

    // Both months in question have 31 days, and the first day of the epoch was a Thursday.
    fun lastSunday(month: String): Instant {
        val end = Instant.parse("$year-$month-31T01:00:00Z")
        return end - ((end.epochSeconds / 1.days.inWholeSeconds + 4) % 7).toInt().days
    }
    val isSummer = now >= lastSunday("03") && now < lastSunday("10")
    return now + if (isSummer) 2.hours else 1.hours
}
