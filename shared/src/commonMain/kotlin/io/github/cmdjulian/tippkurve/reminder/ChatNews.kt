package io.github.cmdjulian.tippkurve.reminder

import com.russhwolf.settings.Settings
import io.github.cmdjulian.tippkurve.chat.ChatMark
import io.github.cmdjulian.tippkurve.chat.ChatMarks
import io.github.cmdjulian.tippkurve.chat.ChatReads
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

    /** What was on Kicktipp the last time. */
    private val seen = ChatMarks(settings, "chatsSeen")

    /** What the user has read in the app. */
    val reads = ChatReads(settings)

    fun enable(enabled: Boolean) {
        settings.putBoolean(CHATS_KEY, enabled)
        clear()
        delivery.watchChats(enabled)
    }

    /** Afterwards all messages up to then count as known. */
    fun clear() = seen.clear()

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
                repository.communities().forEach { community ->
                    val chats = repository.chats(community.slug)
                    if (!isEnabled) return@withTimeoutOrNull
                    seen.start(community.slug, chats.map(Chat::id))
                    chats.forEach { check(community, it) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The next check finds the same messages.
            }
        }
    }

    private suspend fun check(community: Community, chat: Chat) {
        val preview = "${chat.date} ${chat.preview}".hashCode()
        // A chat that somebody has just started is all new.
        val before = seen[chat.id] ?: ChatMark(0, 0)
        if (before.preview == preview) return
        val messages = if (chat.date.isEmpty()) emptyList() else repository.chatMessages(community.slug, chat.id)
        // The user may have switched them off or signed out in the meantime.
        if (!isEnabled) return
        seen[chat.id] = ChatMark(preview, maxOf(before.lastMessage, messages.maxOfOrNull(ChatMessage::id) ?: 0))
        // The first time, everything is old. The chat on the screen shows its messages itself, and nobody wants to hear about a muted one.
        if (before.isOld || ChatReads.visible == chat.id || chat.id in reads.muted) return
        val new = messages.filter { it.id > before.lastMessage && !it.isOwn && !reads.isRead(chat.id, it.id) }.sortedBy(ChatMessage::id)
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

    private companion object {
        const val MAX_SHOWN = 3
        val INTERVAL = 5.minutes
        val MAX_CHECK = 25.seconds

        /** A hidden desktop app and its window must not both look for messages. */
        val running = Mutex()
    }
}

/** Also read by iOS to plan its background task. */
internal const val CHATS_KEY = "chatNews"
