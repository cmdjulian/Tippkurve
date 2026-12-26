package io.github.cmdjulian.tippkurve.chat

import io.github.cmdjulian.tippkurve.kicktipp.Chat
import io.github.cmdjulian.tippkurve.kicktipp.KicktippException
import io.github.cmdjulian.tippkurve.kicktipp.KicktippHttp
import io.github.cmdjulian.tippkurve.kicktipp.KicktippPage
import io.github.cmdjulian.tippkurve.kicktipp.KicktippParser
import io.github.cmdjulian.tippkurve.kicktipp.PageForm
import io.github.cmdjulian.tippkurve.kicktipp.PageFormParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Something about chats that did not work, in words for the user. */
internal class ChatException(message: String) : Exception(message)

/** The chats of one group. */
internal class ChatRepository(private val community: String, private val http: KicktippHttp = KicktippHttp()) {
    suspend fun chats(): List<Chat> = parse {
        val html = http.page("/$community/chatliste")
        // Otherwise all chats would count as new after a page that says something else.
        KicktippParser.chats(html).distinctBy(Chat::id).ifEmpty { if (LIST_ID in html) emptyList() else throw KicktippException.UnexpectedPage() }
    }

    suspend fun contacts(): ChatContacts = parse { ChatParser.contacts(http.page("/$community/chatanlegen")) }

    suspend fun content(chat: ChatRef): ChatContent {
        val content = parse { ChatParser.content(http.open("/$community/chat?${chat.query}")) } ?: throw KicktippException.UnexpectedPage()
        // What the user writes must never end up in another chat.
        val isOther = chat.chatId != null && content.chatId != chat.chatId
        val member = content.form?.hidden?.toMap()?.get(ChatRef.MEMBER_FIELD)
        if (isOther || (chat.memberId != null && member != null && member != chat.memberId)) throw KicktippException.UnexpectedPage()
        return content
    }

    /**
     * Sends [text] and returns the chat with the message in it. [unconfirmedAfter] is from an earlier try, which may
     * have arrived after all. [onSending] gets the last message before this one, right before it leaves.
     */
    suspend fun send(chat: ChatRef, text: String, unconfirmedAfter: Long? = null, onSending: (Long) -> Unit = {}): ChatContent {
        val before = content(chat)
        if (unconfirmedAfter != null && before.contains(text, unconfirmedAfter)) return before
        val form = before.form ?: throw ChatException("In diesem Chat kannst du nur lesen.")
        val limit = form.fields.find { it.name == TEXT_FIELD }?.maxLength
        if (limit != null && text.length > limit) throw ChatException("Die Nachricht ist zu lang, höchstens $limit Zeichen.")
        // Like in a browser.
        val fields = form.filledIn(mapOf(TEXT_FIELD to listOf(text.replace("\n", "\r\n"))))
        if (fields == null || !form.isPost || form.action.substringBefore('?') != "/$community/chat") throw KicktippException.UnexpectedPage()
        onSending(before.lastMessage)
        val answer = answerTo(form, fields)?.let { parse { ChatParser.content(it) } }
        if (answer != null && answer.contains(text, before.lastMessage)) return answer
        val after = try {
            content(if (chat.chatId == null && answer?.chatId != null) chat.copy(chatId = answer.chatId) else chat)
        } catch (e: CancellationException) {
            throw e
        } catch (e: KicktippException.NotLoggedIn) {
            throw e
        } catch (_: Exception) {
            throw ChatException("Unklar, ob die Nachricht angekommen ist. Sie wird beim nächsten Versuch nicht doppelt gesendet.")
        }
        if (after.contains(text, before.lastMessage)) return after
        throw ChatException("Kicktipp hat die Nachricht nicht übernommen.")
    }

    /** Null if the connection broke, when it is unclear whether Kicktipp got the message. */
    private suspend fun answerTo(form: PageForm, fields: List<Pair<String, String>>): KicktippPage? = try {
        http.send(form, fields)
    } catch (e: CancellationException) {
        throw e
    } catch (e: KicktippException.NotLoggedIn) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Only changes the notifications in the form behind [mute], and returns the chat if Kicktipp then shows the opposite. */
    suspend fun switchMute(chat: ChatRef, mute: MuteLink): ChatContent {
        if (!mute.path.startsWith("/$community/")) throw KicktippException.UnexpectedPage()
        val page = http.open(mute.path)
        val form = parse { PageFormParser.form(page.html, MUTE_FORM, page.path) }
        val fields = form?.filledIn(mapOf(MUTE_FIELD to if (mute.isMuted) emptyList() else listOf("true")))
        if (fields == null || !form.isPost || !ChatParser.isMutePage(form.action)) throw KicktippException.UnexpectedPage()
        http.send(form, fields)
        val after = content(chat)
        if (after.mute == null || after.mute.isMuted == mute.isMuted) throw ChatException("Kicktipp hat das nicht bestätigt.")
        return after
    }

    private suspend fun <T> parse(block: suspend () -> T): T = withContext(Dispatchers.Default) { block() }

    private companion object {
        const val TEXT_FIELD = "text"
        const val MUTE_FORM = "chatInboxStummschaltenForm"
        const val MUTE_FIELD = "benachrichtigungenStummschalten"
        const val LIST_ID = "id=\"chats\""
    }
}

/** Whether the user has written [text] after the message with the id [after]. Kicktipp may change spaces and symbols. */
internal fun ChatContent.contains(text: String, after: Long): Boolean = lines.any { it.id > after && it.isOwn && isSameText(it.text, text) }

private val spaces = Regex("""\s+""")

private fun isSameText(stored: String, typed: String): Boolean {
    if (stored.replace(spaces, " ").trim() == typed.replace(spaces, " ").trim()) return true
    val letters = typed.filter(Char::isLetterOrDigit)
    return letters.isNotEmpty() && stored.filter(Char::isLetterOrDigit) == letters
}
