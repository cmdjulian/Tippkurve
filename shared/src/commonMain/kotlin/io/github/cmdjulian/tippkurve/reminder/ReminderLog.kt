package io.github.cmdjulian.tippkurve.reminder

import com.russhwolf.settings.Settings
import kotlin.time.Instant

/** A reminder that this device has shown. [topic] is a matchday or starts with "bonus", see [Reminder.topic]. */
internal data class PastReminder(val at: Instant, val community: String, val topic: String, val title: String, val text: String)

/** Remembers the latest reminders, because no system tells an app what it has shown. */
internal class ReminderLog(private val settings: Settings) {
    /** The latest one first. */
    val entries: List<PastReminder> get() = settings.getStringOrNull(LOG_KEY).orEmpty().lines().mapNotNull(::read)

    fun add(reminders: List<Reminder>) {
        if (reminders.isEmpty()) return
        val added = reminders.map { PastReminder(it.at, it.community, it.topic, it.title, it.text) }
        val lines = (added + entries).distinct().sortedByDescending(PastReminder::at).take(MAX_ENTRIES).map(::write)
        // On a computer a setting can only hold 8192 characters.
        var length = 0
        settings.putString(LOG_KEY, lines.takeWhile { line -> (length + line.length + 1).also { length = it } <= MAX_LENGTH }.joinToString("\n"))
    }

    fun clear() = settings.remove(LOG_KEY)

    private fun write(entry: PastReminder) = with(entry) {
        listOf("${at.epochSeconds}", community, topic, title, text).joinToString("\t") { it.replace('\t', ' ').replace('\n', ' ') }
    }

    private fun read(line: String): PastReminder? {
        val parts = line.split('\t').takeIf { it.size == 5 } ?: return null
        return PastReminder(Instant.fromEpochSeconds(parts[0].toLongOrNull() ?: return null), parts[1], parts[2], parts[3], parts[4])
    }

    private companion object {
        const val LOG_KEY = "reminderLog"
        const val MAX_ENTRIES = 30
        const val MAX_LENGTH = 8000
    }
}
