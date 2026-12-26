package io.github.cmdjulian.tippkurve.chat

import io.github.cmdjulian.tippkurve.kicktipp.KicktippHttp
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.http.parseQueryString

internal class FakeMessage(val id: Long, val sender: String, val text: String, val isOwn: Boolean = false, val day: String = "30.08.2026")

internal class FakeChat(val title: String, val messages: MutableList<FakeMessage> = mutableListOf(), val canWrite: Boolean = true)

/** Kicktipp with the chats of the group "runde", in the markup of its pages. */
internal class FakeChats {
    val chats = mutableMapOf(
        "7" to FakeChat("Forum", mutableListOf(FakeMessage(11, "Ben", "Hallo"), FakeMessage(12, "Ich", "Moin", isOwn = true))),
        "8" to FakeChat("Carla", mutableListOf(FakeMessage(5, "Carla", "Na?"))),
        "9" to FakeChat("Mitteilungen", canWrite = false),
    )
    val muted = mutableSetOf<String>()
    val posts = mutableListOf<Pair<String, String>>()
    val requests = mutableListOf<String>()

    /** What happens instead of storing a message. */
    var rejects = false

    /** The message arrives, but its answer gets lost, and so do the next pages. */
    var breaksAfterPost = false
    var isOffline = false
    var isLoggedOut = false
    var ignoresMute = false
    var asksBeforeMute = false

    /** The chat that already exists with the member. */
    var existingChat: String? = null

    /** A chat whose page is something else. */
    var broken: String? = null

    /** Instead of the list of all chats. */
    var list: String? = null

    val http = KicktippHttp(
        HttpClient(
            MockEngine { request ->
                val path = request.url.encodedPathAndQuery
                requests += path
                if (isLoggedOut) return@MockEngine respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "/runde/profil/login"))
                if (isOffline) return@MockEngine respond("", HttpStatusCode.ServiceUnavailable)
                val query = request.url.encodedQuery.let(::parseQueryString)
                if (request.method == HttpMethod.Post && "stumm" !in path) {
                    val form = parseQueryString(request.body.toByteArray().decodeToString(), decode = true)
                    val id = form["chatId"] ?: "10".also { chats[it] = FakeChat("Dora") }
                    posts += id to form["text"].orEmpty()
                    if (!rejects) add(id, FakeMessage(chats.values.flatMap { it.messages }.maxOf { it.id } + 1, "Ich", form["text"].orEmpty(), isOwn = true))
                    isOffline = breaksAfterPost
                    return@MockEngine respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "/runde/chat?chatId=$id"))
                }
                respond(
                    when (request.url.encodedPath) {
                        "/runde/chatliste" -> list ?: list()
                        "/runde/chat" -> if (broken != null && query["chatId"] == broken) "Fehler" else chat(query["chatId"] ?: existingChat)
                        "/runde/chatanlegen" -> MEMBERS
                        else -> mute(query["chatInboxId"].orEmpty(), isAnswer = request.method == HttpMethod.Post)
                    },
                )
            },
        ) { followRedirects = false },
    ) { "" }

    fun add(chat: String, message: FakeMessage) {
        chats.getValue(chat).messages += message
    }

    private fun mute(id: String, isAnswer: Boolean): String {
        if (asksBeforeMute && !isAnswer) {
            return """<div class="pagecontent"><form action="/runde/chatstummschalten?chatInboxId=$id" method="post"><button>Ja</button></form></div>"""
        }
        if (!ignoresMute) if (id in muted) muted -= id else muted += id
        return ""
    }

    private fun list() = """<div id="chats">""" + chats.entries.joinToString("") { (id, chat) ->
        val last = chat.messages.lastOrNull()
        val date = last?.let { """<div class="date">${it.day}</div>""" }.orEmpty()
        val preview = last?.text ?: "Keine Nachrichten vorhanden."
        """<div class="chat"><a href="/runde/chat?chatId=$id"><div class="title"><div class="text">${chat.title}</div>$date</div>
            <div class="inhalt"><div class="text">$preview</div></div></a></div>"""
    } + "</div>"

    private fun chat(id: String?): String {
        val chat = if (id == null) FakeChat("Dora") else chats[id] ?: return "Chat nicht gefunden"
        val receiver = if (id ==
            null
        ) {
            """<input type="hidden" name="mitgliedIdEmpfaenger" value="70"/>"""
        } else {
            """<input type="hidden" name="chatId" value="$id"/>"""
        }
        val form = """<form id="neueNachrichtForm" action="/runde/chat" method="post">$receiver
            <textarea name="text" maxlength="50"></textarea><button></button></form>"""
        val link = if (id in
            muted
        ) {
            "chatstummschaltungaufheben?chatInboxId=$id\">Stummschaltung aufheben"
        } else {
            "chatstummschalten?chatInboxId=$id\">Stummschalten"
        }
        val rows = chat.messages.reversed().joinToString("") {
            """<div class="daterow"><div class="tagbox">${it.day}</div></div>
               <div data-nachrichtid="${it.id}" class="nachrichtrow ${if (it.isOwn) "right" else "left"}">
               <div class="absender">${it.sender}</div><div class="time">14:21</div><div class="text"><pre>${it.text}</pre></div></div>"""
        }
        return """<div id="pagetitle"><div class="pagetitle">${chat.title}</div><div class="pagetitleSeitenmenue"><a href="/runde/$link</a></div></div>
            <div class="pagecontent"><div id="chat">${form.takeIf { chat.canWrite }.orEmpty()}$rows<div class="menu hidden" id="blaetternPrev"></div></div></div>"""
    }

    private companion object {
        const val MEMBERS = """<div class="pagecontent"><a href="chat?chatId=7">Forum</a><a href="chat?mitgliedIdEmpfaenger=70">Dora</a>
            <a href="chat?mitgliedIdEmpfaenger=70">Dora</a></div>"""
    }
}
