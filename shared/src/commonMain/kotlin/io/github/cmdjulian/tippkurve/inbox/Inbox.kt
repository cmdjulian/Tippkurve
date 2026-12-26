package io.github.cmdjulian.tippkurve.inbox

import com.russhwolf.settings.Settings
import io.github.cmdjulian.tippkurve.chat.ChatReads
import io.github.cmdjulian.tippkurve.chat.ChatRef
import io.github.cmdjulian.tippkurve.home.germanTime
import io.github.cmdjulian.tippkurve.kicktipp.KicktippRepository
import io.github.cmdjulian.tippkurve.kicktipp.isLog
import io.github.cmdjulian.tippkurve.race.parseKickoff
import io.github.cmdjulian.tippkurve.reminder.ReminderLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Clock
import kotlin.time.Instant

/** Something that happened. [time] is German local time, see [germanTime]. */
internal data class InboxEntry(
    val id: String,
    val time: Instant,
    val community: String,
    val communityName: String,
    val title: String,
    val text: String,
    /** What to tip, only for a reminder, see [io.github.cmdjulian.tippkurve.reminder.Reminder.topic]. */
    val topic: String? = null,
    /** Only for a message. */
    val chat: ChatRef? = null,
    val messageId: Long = 0,
)

internal data class InboxState(
    /** The latest one first. Null while they are still loading. */
    val entries: List<InboxEntry>? = null,
    /** True if the messages from Kicktipp are missing or may be outdated. */
    val failed: Boolean = false,
    /** Everything later than this is new to the user. */
    val seenUntil: Instant,
    /** The last message the user has read, by chat id. */
    val read: Map<String, Long> = emptyMap(),
) {
    val unread: Int get() = entries.orEmpty().count(::isUnread)

    fun isUnread(entry: InboxEntry): Boolean = entry.time > seenUntil && entry.messageId.let { it == 0L || it > (read[entry.chat?.chatId] ?: 0) }
}

/** Past reminders of this device and what Kicktipp keeps in the chats of all groups, which has no other history. */
internal class Inbox(
    private val settings: Settings,
    private val repository: KicktippRepository,
    private val log: ReminderLog,
    private val now: () -> Instant = Clock.System::now,
) {
    private val reads = ChatReads(settings)
    private val mutableState = MutableStateFlow(InboxState(seenUntil = firstSeen(), read = readMessages()))
    val state: StateFlow<InboxState> = mutableState.asStateFlow()

    suspend fun load() {
        try {
            val communities = repository.communities()
            val messages = communities.flatMap { community ->
                repository.chats(community.slug).filter { it.date.isNotEmpty() }.flatMap { chat ->
                    repository.chatMessages(community.slug, chat.id)
                        // Nobody needs to be told what they wrote, but the log also contains what the admin has only clicked.
                        .filter { !it.isOwn || chat.isLog }
                        .mapNotNull { message ->
                            InboxEntry(
                                id = "chat/${message.id}",
                                time = parseKickoff(message.time) ?: return@mapNotNull null,
                                community = community.slug,
                                communityName = community.name,
                                title = if (chat.isLog || chat.title == message.sender) chat.title else "${message.sender} in „${chat.title}“",
                                text = message.text,
                                chat = ChatRef(chat.title, chat.id),
                                messageId = message.id,
                            )
                        }
                }
            }
            show(messages, communities.associate { it.slug to it.name }, failed = false)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The reminders are on this device, so they can be shown anyway.
            show(state.value.entries.orEmpty().filter { it.topic == null }, emptyMap(), failed = true)
        }
    }

    fun markSeen() {
        val seen = germanTime(now())
        settings.putLong(SEEN_KEY, seen.epochSeconds)
        mutableState.update { it.copy(seenUntil = seen) }
    }

    /** After the user has read messages in the chats, which are then no longer new here. */
    fun updateRead() = mutableState.update { it.copy(read = readMessages()) }

    private fun readMessages(): Map<String, Long> = reads.marks.all().mapValues { it.value.lastMessage }

    fun clear() {
        log.clear()
        reads.clear()
        settings.remove(SEEN_KEY)
    }

    private fun show(messages: List<InboxEntry>, names: Map<String, String>, failed: Boolean) {
        val reminders = log.entries.map {
            // The text of a reminder starts with the name of the group.
            val name = names[it.community] ?: it.text.substringBefore(": ")
            InboxEntry(
                "reminder/${it.community}/${it.topic}/${it.at}",
                germanTime(it.at),
                it.community,
                name,
                it.title,
                it.text.removePrefix("$name: "),
                it.topic,
            )
        }
        val entries = (messages + reminders).sortedByDescending(InboxEntry::time).take(MAX_ENTRIES)
        mutableState.update { it.copy(entries = entries, failed = failed) }
    }

    /** The first time, everything is old. */
    private fun firstSeen(): Instant {
        settings.getLongOrNull(SEEN_KEY)?.let { return Instant.fromEpochSeconds(it) }
        return germanTime(now()).also { settings.putLong(SEEN_KEY, it.epochSeconds) }
    }

    private companion object {
        const val SEEN_KEY = "inboxSeen"
        const val MAX_ENTRIES = 100
    }
}

/** "Heute", "Gestern" or the date. Both times are German local time. */
internal fun dayTitle(time: Instant, now: Instant): String {
    val (year, month, day) = time.toString().substringBefore('T').split('-')
    return when (now.epochSeconds.floorDiv(DAY) - time.epochSeconds.floorDiv(DAY)) {
        0L -> "Heute"
        1L -> "Gestern"
        else -> "$day.$month.$year"
    }
}

private const val DAY = 24 * 60 * 60L
