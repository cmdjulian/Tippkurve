package io.github.cmdjulian.tippkurve.race

import io.github.cmdjulian.tippkurve.kicktipp.MatchResult
import io.github.cmdjulian.tippkurve.kicktipp.MatchdayOverview
import io.github.cmdjulian.tippkurve.kicktipp.Score
import io.github.cmdjulian.tippkurve.kicktipp.TipRule
import kotlin.time.Instant

internal data class RacePlayer(val id: String, val name: String)

/** The points everybody has from [x] until the next step. */
internal data class RaceStep(
    val x: Float,
    val label: String,
    /** What happened, such as "FC Bayern München – Werder Bremen 2:0". */
    val events: List<String>,
    /** Same order as [Race.players]. */
    val points: List<Int>,
    /** Matchdays won so far, only for a whole season. */
    val wins: List<Int>? = null,
)

internal data class RaceTick(val x: Float, val label: String)

internal data class Race(
    val players: List<RacePlayer>,
    val steps: List<RaceStep>,
    val ticks: List<RaceTick>,
    val live: Boolean = false,
    /** Matches whose goals are unknown, so that only their final points count. */
    val untimed: List<String> = emptyList(),
    /** Only for a whole season. */
    val leads: SeasonLeads? = null,
    /** Included in all points of a whole season, because they do not depend on any match. Null if there are none. */
    val bonus: List<Int>? = null,
) {
    val end: Float get() = steps.last().x

    /** The axis is a bit longer, because nobody could point at the final whistle on its very last pixel. */
    val axisEnd: Float get() = end + end * TAIL + 1

    /** More of them the closer one looks, where [scale] is how far the chart is zoomed in. */
    fun ticksAt(scale: Float): List<RaceTick> = when {
        scale < 2 -> ticks
        ticks !== minuteTicks -> (ticks + steps.filter { it.events.isNotEmpty() }.map { RaceTick(it.x, it.label) }).sortedBy(RaceTick::x)
        else -> (0..end.toInt() step if (scale < 6) 5 else 1).map { RaceTick(it.toFloat(), "$it'") }
    }

    /** What counts in the end, just like in the ranking. */
    val finalPoints: List<Int> get() = steps.last().points

    /** Leaves out the time before anything happened. Over a season, the first half is mostly about tips on a 0:0. */
    val decisiveSteps: List<RaceStep>
        get() = if (leads != null) steps.filter { it.x >= HALF_TIME } else steps.drop(1).ifEmpty { steps }

    fun stepAt(x: Float): RaceStep = steps.lastOrNull { it.x <= x } ?: steps.first()
}

/** On how many of [matchdays] each player was alone in front at some minute after the first goal. */
internal data class SeasonLeads(val matchdays: Int, val led: List<Int>)

/** One match with everybody's points for each of its scores. */
internal class ScoredMatch(
    val name: String,
    val kickoff: Instant?,
    /** Null if the course of the match is unknown. */
    val phases: List<Phase>?,
    val finalPoints: List<Int>,
    val finished: Boolean,
) {
    /** From [minute] on, the score was [score]. */
    class Phase(val minute: Int, val score: Score, val points: List<Int>)

    /** Without a known course the final points count all the time, which does not add a jump that never happened. */
    fun pointsAt(minute: Int): List<Int> = phases?.last { it.minute <= minute }?.points ?: finalPoints
}

/** Everything about a matchday that the curves need. Matches that have not started are left out. */
internal class RaceMatchday(val number: Int, val players: List<RacePlayer>, val matches: List<ScoredMatch>)

private const val HALF_TIME = 45f
private const val TAIL = 0.03f
private val kickoffScore = Score(0, 0)
private const val REGULAR_MINUTES = 90
private const val SHOOTOUT_MINUTE = 121

internal fun raceMatchday(overview: MatchdayOverview, rules: List<TipRule>, find: (MatchResult) -> LeagueMatch?): RaceMatchday {
    val rows = overview.ranking
    val matches = overview.matches.mapIndexedNotNull { index, match ->
        val league = find(match)
        val goals = league?.goals
        val score = match.score ?: goals?.lastOrNull()?.score ?: return@mapIndexedNotNull null
        val finished = match.finished
        val official = rows.map { it.tips.getOrNull(index)?.points ?: 0 }
        fun points(rule: TipRule, result: Score): List<Int>? =
            rows.map { rule.points(it.tips.getOrNull(index)?.tip, result, match.quota) ?: return null }

        // Groups can have special rules. One that does not lead to Kicktipp's own points must not be used.
        val rule = if (finished) rules.find { points(it, score) == official } else rules.find { points(it, score) != null }
        val scores = goals?.let { timeline(it, score, finished) }
        val phases = if (rule == null || scores == null) {
            null
        } else {
            scores.map { ScoredMatch.Phase(it.minute, it.score, points(rule, it.score).orEmpty()) }
        }
        ScoredMatch(
            name = "${match.home} – ${match.away}",
            kickoff = league?.kickoff ?: parseKickoff(match.kickoff),
            phases = phases,
            finalPoints = if (finished) official else phases?.last()?.points ?: official,
            finished = finished,
        )
    }
    return RaceMatchday(overview.matchday, rows.map { RacePlayer(it.participantId, it.name) }, matches)
}

/** The course of a match up to the score that Kicktipp counts, or null if the goals do not lead there. */
private fun timeline(goals: List<Goal>, counted: Score, finished: Boolean): List<Goal>? {
    val all = listOf(Goal(0, kickoffScore)) + goals
    if (!finished) return all
    // A group may only count the first 90 minutes, so later goals are dropped.
    val end = all.indexOfLast { it.score == counted }
    if (end >= 0) return all.subList(0, end + 1)
    // After a penalty shoot-out the counted score has no goals with a minute.
    val last = all.last().score
    val shootout = last.home == last.away && counted.home != counted.away && counted.home >= last.home && counted.away >= last.away
    return if (shootout) all + Goal(SHOOTOUT_MINUTE, counted) else null
}

private fun sum(lists: List<List<Int>>, size: Int): List<Int> = List(size) { index -> lists.sumOf { it[index] } }

private fun RaceMatchday.untimed() = matches.filter { it.phases == null }.map(ScoredMatch::name)

private fun RaceMatchday.live() = matches.any { !it.finished }

/** All matches on top of each other: what if every one of them had ended in this minute? */
internal fun minuteRace(day: RaceMatchday): Race? {
    if (day.matches.none { it.phases != null }) return null
    val goals = day.matches.flatMap { match -> match.phases.orEmpty().drop(1).map { it to match } }
    val lastMinute = maxOf(REGULAR_MINUTES, goals.maxOfOrNull { (phase, _) -> phase.minute } ?: 0)
    fun pointsAt(minute: Int) = sum(day.matches.map { it.pointsAt(minute) }, day.players.size)

    val steps = listOf(RaceStep(0f, "Anpfiff", emptyList(), pointsAt(0))) +
        goals.groupBy { (phase, _) -> phase.minute }.toList().sortedBy { it.first }.map { (minute, scored) ->
            RaceStep(minute.toFloat(), "$minute. Minute", scored.map { (phase, match) -> "${match.name} ${phase.score}" }, pointsAt(minute))
        } +
        RaceStep(lastMinute + 1f, if (day.live()) "Jetzt" else "Abpfiff", emptyList(), sum(day.matches.map { it.finalPoints }, day.players.size))
    return Race(day.players, steps, minuteTicks, day.live(), day.untimed())
}

private val minuteTicks = listOf(0, 15, 30, 45, 60, 75, 90).map { RaceTick(it.toFloat(), "$it'") }

private const val HALF_TIME_BREAK = 17
private const val STOPPAGE = 4
private const val GAP = 12f

/** The matchday as it happened, without the hours in which nobody played. */
internal fun timeRace(day: RaceMatchday): Race? {
    val matches = day.matches.filter { it.kickoff != null }.sortedBy { it.kickoff }
    if (matches.none { it.phases != null }) return null
    fun elapsed(minute: Int) = if (minute <= 45) minute else minute + HALF_TIME_BREAK
    fun start(match: ScoredMatch) = match.kickoff!!.epochSeconds / 60
    fun lastMinute(match: ScoredMatch) = maxOf(REGULAR_MINUTES + STOPPAGE, match.phases?.last()?.minute ?: 0)

    class Event(val time: Long, val match: Int, val text: String?, val points: List<Int>)
    val events = matches.flatMapIndexed { index, match ->
        val goals = match.phases.orEmpty().mapIndexed { number, phase ->
            Event(start(match) + elapsed(phase.minute), index, if (number == 0) null else "${match.name} ${phase.score}", phase.points)
        }
        val whistle = if (!match.finished && match.phases != null) {
            emptyList()
        } else {
            listOf(Event(start(match) + elapsed(lastMinute(match)), index, null, match.finalPoints))
        }
        goals + whistle
    }.sortedBy(Event::time)

    // Position on the axis of every minute at which something happens.
    val position = mutableMapOf<Long, Float>()
    var busyUntil = events.first().time
    var x = 0f
    var previous = busyUntil
    (events.map(Event::time) + matches.map(::start)).distinct().sorted().forEach { time ->
        x += if (time > busyUntil) (busyUntil - previous).coerceAtLeast(0) + minOf(GAP, (time - busyUntil).toFloat()) else (time - previous).toFloat()
        position[time] = x
        previous = time
        matches.filter { start(it) == time }.forEach { busyUntil = maxOf(busyUntil, time + elapsed(lastMinute(it))) }
    }

    val current = MutableList(matches.size) { List(day.players.size) { 0 } }
    val steps = events.groupBy(Event::time).toList().sortedBy { it.first }.map { (time, now) ->
        now.forEach { current[it.match] = it.points }
        RaceStep(position.getValue(time), clock(time), now.mapNotNull(Event::text), sum(current, day.players.size))
    }
    val ticks = matches.map(::start).distinct().map { RaceTick(position.getValue(it), clock(it)) }
    return Race(day.players, steps, ticks, day.live(), day.untimed())
}

private val weekdays = listOf("Do", "Fr", "Sa", "So", "Mo", "Di", "Mi") // 1970 began on a Thursday

private fun clock(epochMinutes: Long): String {
    val minutes = epochMinutes.mod(24 * 60)
    val weekday = weekdays[epochMinutes.floorDiv(24L * 60).mod(7)]
    return "$weekday ${(minutes / 60).toString().padStart(2, '0')}:${(minutes % 60).toString().padStart(2, '0')}"
}

/**
 * The whole season, as if every match had ended in the same minute.
 *
 * @param totals everybody's points in the ranking, with bonus
 */
internal fun seasonRace(days: List<RaceMatchday>, totals: Map<String, Int> = emptyMap()): Race? {
    // A matchday without any goal times still counts with its final points.
    val played = days.filter { it.matches.isNotEmpty() }
    val timed = played.mapNotNull(::minuteRace)
    if (timed.isEmpty()) return null
    val players = played.flatMap(RaceMatchday::players).distinctBy(RacePlayer::id)

    val official = IntArray(players.size)
    played.forEach { day ->
        val dayPoints = sum(day.matches.map(ScoredMatch::finalPoints), day.players.size)
        day.players.forEachIndexed { index, player -> official[players.indexOfFirst { it.id == player.id }] += dayPoints[index] }
    }
    val bonus = players.mapIndexed { index, player -> (totals[player.id] ?: official[index]) - official[index] }

    fun step(x: Float, label: String, pointsOf: (ScoredMatch) -> List<Int>): RaceStep {
        val points = bonus.toIntArray()
        val wins = IntArray(players.size)
        played.forEach { day ->
            val dayPoints = sum(day.matches.map(pointsOf), day.players.size)
            val best = dayPoints.maxOrNull() ?: 0
            day.players.forEachIndexed { index, player ->
                val overall = players.indexOfFirst { it.id == player.id }
                points[overall] += dayPoints[index]
                if (best > 0 && dayPoints[index] == best) wins[overall]++
            }
        }
        return RaceStep(x, label, emptyList(), points.toList(), wins.toList())
    }
    val steps = (0..REGULAR_MINUTES).map { minute -> step(minute.toFloat(), "$minute. Minute") { it.pointsAt(minute) } } +
        step(REGULAR_MINUTES + 1f, "Abpfiff") { it.finalPoints }
    val led = IntArray(players.size)
    timed.forEach { race ->
        race.steps.drop(1).mapNotNull { step ->
            val best = step.points.max()
            race.players[step.points.indexOf(best)].id.takeIf { step.points.count { it == best } == 1 }
        }.distinct().forEach { id -> led[players.indexOfFirst { it.id == id }]++ }
    }
    return Race(
        players = players,
        steps = steps,
        ticks = minuteTicks,
        untimed = played.flatMap { it.untimed() },
        leads = SeasonLeads(timed.size, led.toList()),
        bonus = bonus.takeIf { all -> all.any { it != 0 } },
    )
}

internal data class RaceInsights(
    /** Highest points of each player at any time. */
    val peaks: List<Int>,
    /** The first step with that peak. */
    val peakSteps: List<RaceStep>,
    /** Share of the time in which each player was in front, alone or shared. */
    val leadShare: List<Float>,
    /** When the player's lead over the best other one was largest, and how large. Negative if they never led. */
    val bestMoments: List<Pair<RaceStep, Int>>,
)

internal fun insights(race: Race): RaceInsights {
    val indices = race.players.indices
    val peaks = indices.map { player -> race.steps.maxOf { it.points[player] } }
    return RaceInsights(
        peaks = peaks,
        peakSteps = indices.map { player -> race.steps.first { it.points[player] == peaks[player] } },
        leadShare = indices.map { player ->
            val led = race.steps.zipWithNext().filter { (step, _) -> step.points[player] > 0 && step.points[player] == step.points.max() }
                .sumOf { (step, next) -> (next.x - step.x).toDouble() }
            if (race.end > 0) (led / race.end).toFloat() else 0f
        },
        bestMoments = indices.map { player ->
            race.decisiveSteps.map { step -> step to step.points[player] - (indices.filter { it != player }.maxOfOrNull { step.points[it] } ?: 0) }
                .maxBy { (_, lead) -> lead }
        },
    )
}
