package io.github.cmdjulian.tippkurve.reminder

import io.github.cmdjulian.tippkurve.home.germanTime
import io.github.cmdjulian.tippkurve.home.nextMissingTips
import io.github.cmdjulian.tippkurve.kicktipp.BonusTip
import io.github.cmdjulian.tippkurve.kicktipp.Community
import io.github.cmdjulian.tippkurve.kicktipp.OwnTips
import io.github.cmdjulian.tippkurve.race.parseKickoff
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** How long before the deadline somebody is reminded. */
private val leadTimes = listOf(24.hours, 2.hours)

/** [topic] tells the matchdays and bonus questions of one group apart. */
internal data class Reminder(
    val community: String,
    val topic: String,
    val at: Instant,
    val deadline: Instant,
    val title: String,
    val text: String,
) {
    /** The same for all reminders about the same tips, so that the later one replaces the earlier one. */
    val key: String get() = "$community/$topic"
    val id: String get() = "$key/${at.epochSeconds}"
}

/** Everything to be reminded of in one group, from [from] on. */
internal fun remindersFor(community: Community, upcoming: List<OwnTips>, bonus: List<BonusTip>, from: Instant): List<Reminder> {
    val matches = upcoming.mapNotNull { matchday ->
        val missing = nextMissingTips(listOf(matchday)) ?: return@mapNotNull null
        val first = missing.tips.first { it.kickoff == missing.kickoff }
        val count = missing.tips.size
        Topic(
            name = "${matchday.matchday}",
            deadline = missing.kickoff,
            title = if (count == 1) "Dir fehlt noch 1 Tipp" else "Dir fehlen noch $count Tipps",
            subject = "${first.home} – ${first.away}",
        )
    }
    val questions = bonus.filter(BonusTip::isOpen).mapNotNull(BonusTip::own).groupBy { it.deadline }.map { (deadline, open) ->
        Topic(
            name = "bonus $deadline",
            deadline = deadline,
            title = if (open.size == 1) "1 Bonusfrage ist noch offen" else "${open.size} Bonusfragen sind noch offen",
            subject = open.singleOrNull()?.question ?: "die Bonusfragen",
        )
    }
    return (matches + questions).flatMap { topic ->
        val deadline = parseKickoff(topic.deadline)?.let(::fromGermanTime) ?: return@flatMap emptyList()
        val (date, time) = topic.deadline.split(' ', limit = 2)
        leadTimes.map { deadline - it }.filter { it >= from }.map { at ->
            Reminder(
                community = community.slug,
                topic = topic.name,
                at = at,
                deadline = deadline,
                title = topic.title,
                text = "${community.name}: Tippschluss für ${topic.subject} ist am ${date.dropLast(2)} um $time Uhr.",
            )
        }
    }
}

private class Topic(val name: String, val deadline: String, val title: String, val subject: String)

/** The opposite of [germanTime]. */
internal fun fromGermanTime(german: Instant): Instant =
    listOf(1.hours, 2.hours).map { german - it }.firstOrNull { germanTime(it) == german } ?: (german - 1.hours)
