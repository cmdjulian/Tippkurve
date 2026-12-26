package io.github.cmdjulian.tippkurve.chat

import io.github.cmdjulian.tippkurve.inbox.dayTitle
import io.github.cmdjulian.tippkurve.race.parseKickoff
import kotlin.time.Instant

internal sealed interface ChatRow {
    val key: String

    data class Day(val title: String, override val key: String) : ChatRow

    /** [isFirst] of several in a row by the same person, which is the one with the name. */
    data class Message(val line: ChatLine, val isFirst: Boolean) : ChatRow {
        override val key get() = "${line.id}"
    }
}

/** From bottom to top: the messages of a day and then its date. [lines] start with the latest one, [now] is German local time. */
internal fun chatRows(lines: List<ChatLine>, now: Instant): List<ChatRow> = lines.flatMapIndexed { index, line ->
    val older = lines.getOrNull(index + 1)
    val startsDay = older == null || older.day != line.day
    val isFirst = startsDay || older.sender != line.sender || older.isOwn != line.isOwn
    listOfNotNull(
        ChatRow.Message(line, isFirst),
        ChatRow.Day(dayOf(line, now), "day/${line.id}").takeIf { startsDay && line.day.isNotEmpty() },
    )
}

private fun dayOf(line: ChatLine, now: Instant): String = asKickoff(line.day)?.let { dayTitle(it, now) } ?: line.day

/** "30.08.2026" as the start of that day. */
private fun asKickoff(day: String): Instant? = day.takeIf { it.length == 10 }?.let { parseKickoff("${it.take(6)}${it.takeLast(2)} 00:00") }

/** The date of the last message in the list of chats, without the century. */
internal fun shortDay(date: String, now: Instant): String {
    val title = asKickoff(date)?.let { dayTitle(it, now) } ?: return date
    return if (title == date) date.take(6) + date.takeLast(2) else title
}
