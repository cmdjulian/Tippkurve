package io.github.cmdjulian.tippkurve.chat

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.delete
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.cmdjulian.tippkurve.kicktipp.Chat
import io.github.cmdjulian.tippkurve.kicktipp.KicktippException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class OpenChat(
    val ref: ChatRef,
    /** Null while it loads for the first time. */
    val content: ChatContent? = null,
    /** Loading did not work. What was there before is still in [content]. */
    val error: String? = null,
    val isSending: Boolean = false,
    /** Why the last action did not work. */
    val failure: String? = null,
    val isMuting: Boolean = false,
)

internal data class ChatsState(
    val chats: List<Chat>? = null,
    val error: String? = null,
    /** How many new messages there are, by chat id. */
    val unread: Map<String, Int> = emptyMap(),
    val muted: Set<String> = emptySet(),
    val open: OpenChat? = null,
    val contacts: ChatContacts? = null,
    val contactsError: String? = null,
    val sessionExpired: Boolean = false,
)

/** The chats of one group. Functions return their job, so that a test can wait for it. */
internal class ChatViewModel(
    private val community: String,
    private val reads: ChatReads,
    private val repository: ChatRepository = ChatRepository(community),
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(ChatsState(muted = reads.muted))
    val state: StateFlow<ChatsState> = mutableState.asStateFlow()

    /** What the user has typed, by chat, so that nothing gets lost while looking at something else. */
    private val drafts = mutableMapOf<String, TextFieldState>()

    /** A message that may have arrived although sending failed. */
    private class Unconfirmed(val text: String, val after: Long)

    private val unconfirmed = mutableMapOf<String, Unconfirmed>()

    /** What the entries in the list looked like when their new messages were counted. */
    private val counted = mutableMapOf<String, Int>()
    private var listJob: Job? = null
    private var chatJob: Job? = null
    private var isReading = false

    /** Leaving a chat must not make it possible to send the same message once more. */
    private val sending = mutableSetOf<String>()
    private val failures = mutableMapOf<String, String>()

    fun draft(chat: ChatRef): TextFieldState = drafts.getOrPut(chat.query) { TextFieldState(reads.draft(chat.query)) }

    /** After every change, for the case that the app or the session ends before the message is sent. */
    fun saveDraft(chat: ChatRef) = reads.saveDraft(chat.query, draft(chat).text.toString())

    /** Also from before a restart, as long as its text is still there. */
    private fun unconfirmed(chat: ChatRef): Unconfirmed? = unconfirmed[chat.query]
        ?: draft(chat).text.toString().trim().let { text -> reads.unconfirmed(chat.query, text)?.let { Unconfirmed(text, it) } }

    private fun setUnconfirmed(chat: ChatRef, message: Unconfirmed?) {
        if (message == null) {
            unconfirmed.remove(chat.query)
            reads.removeUnconfirmed(chat.query)
        } else {
            unconfirmed[chat.query] = message
            reads.saveUnconfirmed(chat.query, message.text, message.after)
        }
    }

    fun loadList(): Job = listJob?.takeIf { it.isActive } ?: viewModelScope.launch {
        attempt({ error -> mutableState.update { it.copy(error = error) } }) {
            val chats = repository.chats()
            mutableState.update { it.copy(chats = chats, error = null) }
            reads.marks.start(community, chats.map(Chat::id))
            chats.forEach {
                try {
                    count(it)
                } catch (e: KicktippException.NotLoggedIn) {
                    throw e
                } catch (_: KicktippException) {
                    // One chat that does not open says nothing about the others.
                }
            }
        }
    }.also { listJob = it }

    /** Kicktipp does not tell what is new, so a chat with a changed entry is looked at more closely. */
    private suspend fun count(chat: Chat) {
        val preview = "${chat.date} ${chat.preview}".hashCode()
        if (isReading(chat.id) || counted[chat.id] == preview || reads.marks[chat.id]?.preview == preview) return
        val lines = if (chat.date.isEmpty()) emptyList() else repository.content(ChatRef(chat.title, chat.id)).lines
        // Only now, because the user may have read it in the meantime.
        val mark = reads.marks[chat.id] ?: ChatMark(0, 0)
        val new = if (mark.isOld || isReading(chat.id)) 0 else lines.count { !it.isOwn && it.id > mark.lastMessage }
        if (new == 0) reads.marks[chat.id] = ChatMark(preview, maxOf(mark.lastMessage, lines.firstOrNull()?.id ?: 0)) else counted[chat.id] = preview
        mutableState.update { it.copy(unread = if (new == 0) it.unread - chat.id else it.unread + (chat.id to new)) }
    }

    private fun isReading(chatId: String) = isReading && state.value.open?.ref?.chatId == chatId

    fun open(chat: ChatRef): Job {
        if (state.value.open?.ref?.query == chat.query) return loadChat()
        chatJob?.cancel()
        mutableState.update { it.copy(open = OpenChat(chat, isSending = chat.query in sending, failure = failures[chat.query])) }
        ChatReads.visible = chat.chatId.takeIf { isReading }
        return loadChat()
    }

    fun close() {
        chatJob?.cancel()
        ChatReads.visible = null
        mutableState.update { it.copy(open = null) }
    }

    /** [reading] is true while the user can see the page. */
    fun setReading(reading: Boolean) {
        isReading = reading
        ChatReads.visible = state.value.open?.ref?.chatId.takeIf { reading }
        markRead()
    }

    /** Also looks for new messages in the chat that is open. */
    fun loadChat(): Job {
        chatJob?.takeIf { it.isActive }?.let { return it }
        val open = state.value.open ?: return Job().apply { complete() }
        // The answer to sending is newer anyway.
        if (open.content != null && (open.isSending || open.isMuting)) return Job().apply { complete() }
        return viewModelScope.launch {
            attempt({ error -> updateOpen(open.ref) { it.copy(error = error) } }) {
                val content = repository.content(open.ref)
                show(open.ref, content)
            }
        }.also { chatJob = it }
    }

    private fun show(chat: ChatRef, content: ChatContent) {
        val before = state.value.open?.takeIf { it.ref.query == chat.query }
        // The first message turns a member into a chat.
        val ref = if (chat.chatId == null && content.chatId != null) chat.copy(chatId = content.chatId) else chat
        if (ref != chat) {
            unconfirmed(chat)?.let { setUnconfirmed(ref, it) }
            setUnconfirmed(chat, null)
            moveDraft(chat, ref)
        }
        var failure: String? = before?.failure
        unconfirmed(ref)?.takeIf { content.contains(it.text, it.after) }?.let {
            clearDraft(ref, it.text)
            failures.remove(ref.query)
            failure = null
        }
        val id = content.chatId
        if (id != null && content.mute != null) reads.setMuted(id, content.mute.isMuted)
        mutableState.update { it.copy(muted = reads.muted) }
        if (before == null) return
        mutableState.update {
            it.copy(open = before.copy(ref = ref, content = content.after(before.content), error = null, failure = failure))
        }
        if (isReading) ChatReads.visible = ref.chatId
        markRead()
        if (before.content != null && before.content.lastMessage != content.lastMessage) loadList()
    }

    /** Also what was typed before a restart, and never over something else. */
    private fun moveDraft(from: ChatRef, to: ChatRef) {
        val typed = draft(from)
        val there = draft(to).text
        if (typed.text.isNotBlank() && there.isNotBlank()) typed.edit { append("\n$there") }
        if (typed.text.isNotBlank()) drafts[to.query] = typed
        drafts.remove(from.query)
        reads.saveDraft(from.query, "")
        saveDraft(to)
    }

    private fun markRead() {
        val content = state.value.open?.content ?: return
        if (!isReading || content.chatId == null) return
        reads.markRead(content.chatId, content.lastMessage)
        counted.remove(content.chatId)
        mutableState.update { it.copy(unread = it.unread - content.chatId) }
    }

    fun send(): Job? {
        val open = state.value.open ?: return null
        val text = draft(open.ref).text.toString().trim()
        val key = open.ref.query
        if (text.isEmpty() || key in sending || open.content?.form == null) return null
        sending += key
        failures.remove(key)
        updateOpen(open.ref) { it.copy(isSending = true, failure = null) }
        saveDraft(open.ref)
        chatJob?.cancel()
        return viewModelScope.launch {
            var failure: String? = null
            attempt({ failure = it }) {
                val earlier = unconfirmed(open.ref)?.takeIf { it.text == text }
                val content = repository.send(open.ref, text, earlier?.after) {
                    // From here on nobody knows until Kicktipp shows it, not even if the app ends.
                    setUnconfirmed(open.ref, Unconfirmed(text, earlier?.after ?: it))
                }
                clearDraft(open.ref, text)
                show(open.ref, content)
            }
            sending -= key
            failure?.let { failures[key] = it }
            // The chat may have got its id with this message.
            mutableState.update { state ->
                val current = state.open?.takeIf { it.ref.query == key || (it.ref.memberId != null && it.ref.memberId == open.ref.memberId) }
                if (current == null) state else state.copy(open = current.copy(isSending = false, failure = failure))
            }
        }
    }

    /** Leaves alone what the user has typed while the message was on its way. */
    private fun clearDraft(chat: ChatRef, sent: String) {
        setUnconfirmed(chat, null)
        draft(chat).edit {
            val start = asCharSequence().indexOfFirst { !it.isWhitespace() }
            if (start < 0 || !asCharSequence().startsWith(sent, start)) return@edit
            val rest = asCharSequence().drop(start + sent.length)
            // The user went on with the same word, so this is another message.
            if (rest.firstOrNull()?.isWhitespace() == false) return@edit
            delete(0, start + sent.length + rest.takeWhile(Char::isWhitespace).length)
        }
        saveDraft(chat)
    }

    fun switchMute(): Job? {
        val open = state.value.open ?: return null
        val mute = open.content?.mute ?: return null
        if (open.isMuting || open.isSending) return null
        updateOpen(open.ref) { it.copy(isMuting = true, failure = null) }
        chatJob?.cancel()
        return viewModelScope.launch {
            var failure: String? = null
            attempt({ failure = it }) { show(open.ref, repository.switchMute(open.ref, mute)) }
            updateOpen(open.ref) { it.copy(isMuting = false, failure = failure) }
        }
    }

    fun loadContacts(): Job {
        mutableState.update { it.copy(contactsError = null) }
        return viewModelScope.launch {
            attempt({ error -> mutableState.update { it.copy(contactsError = error) } }) {
                val contacts = repository.contacts()
                mutableState.update { it.copy(contacts = contacts) }
            }
        }
    }

    private fun updateOpen(chat: ChatRef, change: (OpenChat) -> OpenChat) =
        mutableState.update { state -> state.open?.takeIf { it.ref == chat }?.let { state.copy(open = change(it)) } ?: state }

    private suspend fun attempt(onError: (String) -> Unit, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: KicktippException.NotLoggedIn) {
            onError(KicktippException.NotLoggedIn().message.orEmpty())
            mutableState.update { it.copy(sessionExpired = true) }
        } catch (e: KicktippException) {
            onError(e.message.orEmpty())
        } catch (e: ChatException) {
            onError(e.message.orEmpty())
        } catch (_: Exception) {
            onError("Keine Verbindung zu Kicktipp.")
        }
    }
}
