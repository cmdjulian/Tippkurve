package io.github.cmdjulian.tippkurve.chat

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Document
import io.github.cmdjulian.tippkurve.kicktipp.KicktippPage
import io.github.cmdjulian.tippkurve.kicktipp.PageForm
import io.github.cmdjulian.tippkurve.kicktipp.PageFormParser

/** Leads to a chat. One that nobody has started yet is only known by the member on the other side. */
internal data class ChatRef(val title: String, val chatId: String? = null, val memberId: String? = null) {
    val query: String get() = if (chatId != null) "chatId=$chatId" else "$MEMBER_FIELD=$memberId"

    companion object {
        const val MEMBER_FIELD = "mitgliedIdEmpfaenger"
    }
}

/** Later lines have higher ids. [day] looks like "30.08.2026" and [time] like "14:21". */
internal data class ChatLine(val id: Long, val sender: String, val text: String, val isOwn: Boolean, val day: String, val time: String)

/** Switches the notifications of Kicktipp for a chat, with what Kicktipp calls it. */
internal data class MuteLink(val path: String, val text: String) {
    val isMuted: Boolean get() = "/$MUTE_PAGE?" !in path || "aufheben" in text.lowercase()

    companion object {
        const val MUTE_PAGE = "chatstummschalten"
    }
}

internal data class ChatContent(
    val chatId: String?,
    val title: String,
    /** The latest one first. */
    val lines: List<ChatLine>,
    /** Null if the user can only read here. */
    val form: PageForm?,
    val mute: MuteLink?,
    /** Kicktipp has more than it shows on one page. */
    val hasOlder: Boolean = false,
    /** Kicktipp writes it, so nobody talks to anybody in it. */
    val isLog: Boolean = false,
) {
    val lastMessage: Long get() = lines.firstOrNull()?.id ?: 0

    /** Keeps what was loaded before and no longer fits on the page of Kicktipp, unless messages in between would be missing. */
    fun after(before: ChatContent?): ChatContent {
        val first = lines.lastOrNull()?.id ?: return this
        if (before == null || !hasOlder || first > before.lastMessage) return this
        return copy(lines = lines + before.lines.filter { it.id < first })
    }
}

/** Members to start a chat with. [isComplete] is false if Kicktipp only shows some of them. */
internal data class ChatContacts(val members: List<ChatRef>, val isComplete: Boolean)

internal object ChatParser {
    private const val FORM_ID = "neueNachrichtForm"
    private const val LOG_TITLE = "Logbuch"
    private const val MEMBER_LINK = "${ChatRef.MEMBER_FIELD}="
    private const val CHAT_LINK = "chatId="

    /** Null if the page is not a chat. */
    fun content(page: KicktippPage): ChatContent? {
        val document = Ksoup.parse(page.html)
        val chat = document.getElementById("chat") ?: return null
        val title = document.selectFirst(".pagetitle")?.text()?.trim().orEmpty()
        val form = chat.getElementById(FORM_ID)?.let { PageFormParser.parse(it, page.path) }
        var day = ""
        val lines = chat.select(".daterow, [data-nachrichtid]").mapNotNull { row ->
            if (row.hasClass("daterow")) {
                day = row.text().trim()
                return@mapNotNull null
            }
            ChatLine(
                id = row.attr("data-nachrichtid").toLongOrNull() ?: return@mapNotNull null,
                sender = row.selectFirst(".absender")?.text()?.trim().orEmpty(),
                text = row.selectFirst("pre")?.wholeText()?.replace("\r", "")?.trim().orEmpty(),
                isOwn = row.hasClass("right"),
                day = day,
                time = row.selectFirst(".time")?.text()?.trim().orEmpty(),
            )
        }
        return ChatContent(
            chatId = form?.hidden?.toMap()?.get("chatId")?.ifEmpty { null } ?: parameter(page.path, CHAT_LINK),
            title = title,
            lines = lines.distinctBy(ChatLine::id).sortedByDescending(ChatLine::id),
            // Kicktipp lets the admin write into its log, but nobody has a conversation there.
            form = form.takeIf { title != LOG_TITLE },
            mute = mute(document, page.path),
            hasOlder = chat.getElementById("blaetternPrev")?.hasClass("hidden") == false,
            isLog = title == LOG_TITLE,
        )
    }

    private fun mute(document: Document, path: String): MuteLink? = document.select(".pagetitleSeitenmenue a[href]")
        .map { MuteLink(PageFormParser.resolve(it.attr("href"), path), it.text().trim()) }
        .find { isMutePage(it.path) }

    /** Only looks at the page, because the name of a group may contain anything, and another link there empties the chat. */
    fun isMutePage(path: String): Boolean = path.substringBefore('?').substringAfterLast('/').let { "stumm" in it || "lautschalten" in it }

    /** Chats that already exist are in the list, so this is only about members. */
    fun contacts(html: String): ChatContacts {
        val document = Ksoup.parse(html)
        val members = document.select(".pagecontent a[href*=$MEMBER_LINK]").mapNotNull { link ->
            parameter(link.attr("href"), MEMBER_LINK)?.let { ChatRef(link.text().trim(), memberId = it) }
        }
        return ChatContacts(
            members.distinctBy(ChatRef::memberId),
            isComplete = document.selectFirst("#tipperauswahlForm, #tipperauswahlNextRow, #teammitgliederauswahlForm") == null,
        )
    }

    private fun parameter(link: String, name: String): String? = link.substringAfter(name, "").substringBefore('&').ifEmpty { null }
}
