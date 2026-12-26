package io.github.cmdjulian.tippkurve.chat

import com.russhwolf.settings.Settings

/** What is known about a chat: a hash of its entry in the list, which only changes with new messages, and its last message. */
internal data class ChatMark(val preview: Int, val lastMessage: Long) {
    /** Everything in the chat is older than the first look at its group. */
    val isOld: Boolean get() = lastMessage < 0
}

/** Remembers a [ChatMark] by chat id below [key], also after a restart. */
internal class ChatMarks(private val settings: Settings, private val key: String) {
    fun all(): Map<String, ChatMark> = settings.getStringOrNull(key).orEmpty().lines().mapNotNull { line ->
        val (id, preview, last) = line.split(' ').takeIf { it.size == 3 } ?: return@mapNotNull null
        id to ChatMark(preview.toIntOrNull() ?: return@mapNotNull null, last.toLongOrNull() ?: return@mapNotNull null)
    }.toMap()

    operator fun get(id: String): ChatMark? = all()[id]

    operator fun set(id: String, mark: ChatMark) {
        if (this[id] != mark) save(all() - id + (id to mark))
    }

    /** The first time a [group] is seen, all its chats are old. A chat that turns up later is new, with everything in it. */
    fun start(group: String, chats: List<String>) {
        val known = all()
        val name = "group/$group"
        if (chats.isEmpty() || name in known) return
        save(known + (chats - known.keys).associateWith { ChatMark(0, -1) } + (name to ChatMark(0, 0)))
    }

    fun clear() = settings.remove(key)

    private fun save(marks: Map<String, ChatMark>) = settings.putString(
        key,
        marks.entries.toList().takeLast(MAX_MARKS).joinToString("\n") { (id, mark) -> "$id ${mark.preview} ${mark.lastMessage}" },
    )

    private companion object {
        /** The settings of a desktop only take 8192 characters. */
        const val MAX_MARKS = 180
    }
}

/** What the user has read in the app and which chats are muted, shared by the chats, the inbox and the notifications. */
internal class ChatReads(private val settings: Settings) {
    val marks = ChatMarks(settings, "chatsRead")

    var muted: Set<String>
        get() = settings.getStringOrNull(MUTED_KEY).orEmpty().split(' ').filter(String::isNotEmpty).toSet()
        private set(value) = settings.putString(MUTED_KEY, value.joinToString(" "))

    fun setMuted(chat: String, on: Boolean) {
        val before = muted
        if ((chat in before) != on) muted = if (on) before + chat else before - chat
    }

    /** The entry in the list stays unknown, so that the next look at it checks whether there is even more. */
    fun markRead(chat: String, lastMessage: Long) {
        val before = marks[chat]
        if (before == null || lastMessage > before.lastMessage) marks[chat] = ChatMark(before?.preview ?: 0, lastMessage)
    }

    fun isRead(chat: String, message: Long): Boolean = message <= (marks[chat]?.lastMessage ?: -1)

    /** What the user has typed for [chat] but not sent. */
    fun draft(chat: String): String = settings.getString(DRAFT_KEY + chat, "")

    fun saveDraft(chat: String, text: String) {
        if (text.isBlank()) settings.remove(DRAFT_KEY + chat) else settings.putString(DRAFT_KEY + chat, text.take(MAX_DRAFT))
    }

    /** The last message before one that may have arrived although sending failed. Null if [text] is not that message. */
    fun unconfirmed(chat: String, text: String): Long? {
        val (after, hash) = settings.getStringOrNull(SENT_KEY + chat)?.split(' ')?.takeIf { it.size == 2 } ?: return null
        return after.toLongOrNull()?.takeIf { hash == "${text.hashCode()}" }
    }

    fun saveUnconfirmed(chat: String, text: String, after: Long) = settings.putString(SENT_KEY + chat, "$after ${text.hashCode()}")

    fun removeUnconfirmed(chat: String) = settings.remove(SENT_KEY + chat)

    fun clear() {
        marks.clear()
        settings.remove(MUTED_KEY)
        settings.keys.filter { it.startsWith(DRAFT_KEY) || it.startsWith(SENT_KEY) }.forEach(settings::remove)
    }

    companion object {
        private const val MUTED_KEY = "chatsMuted"
        private const val DRAFT_KEY = "chatDraft/"
        private const val SENT_KEY = "chatSent/"

        /** The settings of a desktop take no more. */
        private const val MAX_DRAFT = 8000

        /** The chat in front of the user right now, for all that work with the same chats. */
        var visible: String? = null
    }
}
