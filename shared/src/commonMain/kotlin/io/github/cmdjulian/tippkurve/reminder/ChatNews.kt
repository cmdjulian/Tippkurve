package io.github.cmdjulian.tippkurve.reminder

import com.russhwolf.settings.Settings
import io.github.cmdjulian.tippkurve.kicktipp.Chat
import io.github.cmdjulian.tippkurve.kicktipp.ChatMessage
import io.github.cmdjulian.tippkurve.kicktipp.Community
import io.github.cmdjulian.tippkurve.kicktipp.KicktippRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Kicktipp only sends push messages to its own app, so this one looks for new chat messages from time to time. */
internal class ChatNews(
    private val settings: Settings,
    private val repository: KicktippRepository,
    private val delivery: ReminderDelivery = reminderDelivery(),
) {
    val isEnabled: Boolean get() = settings.getBoolean(CHATS_KEY, false)

    /** What was on Kicktipp the last time, by chat id. */
    private class Seen(val preview: Int, val lastMessage: Long)

    fun enable(enabled: Boolean) {
        settings.putBoolean(CHATS_KEY, enabled)
        clear()
        delivery.watchChats(enabled)
    }

    /** Afterwards all messages up to then count as known. */
    fun clear() = settings.remove(SEEN_KEY)

    /** Plans the checks in the background again, which a restart of the device deletes. */
    fun resume() {
        if (isEnabled) delivery.watchChats(true)
    }

    /** Runs for as long as the app is open. */
    suspend fun run() = running.withLock {
        resume()
        while (true) {
            check()
            delay(INTERVAL)
        }
    }

    suspend fun check() {
        if (!isEnabled) return
        withTimeoutOrNull(MAX_CHECK) {
            try {
                repository.communities().forEach { community -> repository.chats(community.slug).forEach { check(community, it) } }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The next check finds the same messages.
            }
        }
    }

    private suspend fun check(community: Community, chat: Chat) {
        val preview = "${chat.date} ${chat.preview}".hashCode()
        val before = readSeen()[chat.id]
        if (before?.preview == preview) return
        val messages = if (chat.date.isEmpty()) emptyList() else repository.chatMessages(community.slug, chat.id)
        // The user may have switched them off or signed out in the meantime.
        if (!isEnabled) return
        val last = maxOf(before?.lastMessage ?: 0, messages.maxOfOrNull(ChatMessage::id) ?: 0)
        settings.putString(
            SEEN_KEY,
            (readSeen() + (chat.id to Seen(preview, last))).map { (id, seen) -> "$id ${seen.preview} ${seen.lastMessage}" }.joinToString("\n"),
        )
        // The first time, everything is old.
        if (before == null) return
        val new = messages.filter { it.id > before.lastMessage && !it.isOwn }.sortedBy(ChatMessage::id)
        if (new.isEmpty()) return
        delivery.showNow(
            key = "chat/${chat.id}",
            group = community.slug,
            title = "${community.name}: ${chat.title}",
            text = (
                listOf("${new.size} neue Nachrichten").takeIf { new.size > MAX_SHOWN }.orEmpty() +
                    new.takeLast(MAX_SHOWN).map { "${it.sender}: ${it.text}" }
                ).joinToString("\n"),
        )
    }

    private fun readSeen(): Map<String, Seen> = settings.getStringOrNull(SEEN_KEY).orEmpty().lines().mapNotNull { line ->
        val (id, preview, last) = line.split(' ').takeIf { it.size == 3 } ?: return@mapNotNull null
        id to Seen(preview.toIntOrNull() ?: return@mapNotNull null, last.toLongOrNull() ?: return@mapNotNull null)
    }.toMap()

    private companion object {
        const val SEEN_KEY = "chatsSeen"
        const val MAX_SHOWN = 3
        val INTERVAL = 5.minutes
        val MAX_CHECK = 25.seconds

        /** A hidden desktop app and its window must not both look for messages. */
        val running = Mutex()
    }
}

/** Also read by iOS to plan its background task. */
internal const val CHATS_KEY = "chatNews"
