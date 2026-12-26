package io.github.cmdjulian.tippkurve.groups

import io.github.cmdjulian.tippkurve.kicktipp.KicktippHttp
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.headersOf
import io.ktor.http.parseQueryString

internal fun content(html: String, title: String = "") = """<div id="title"><h1 class="line1">$title</h1></div><div class="pagecontent">$html</div>"""

/** Shortened from Kicktipp's page for a new group. [nameError] is what it says next to the name. */
internal fun createHtml(nameError: String? = null) = content(
    """<form id="tipprundeAnlegenForm" action="/info/tippspiel/anlegen" method="post"><div class="formrow"><div class="formlabel">Wettbewerb</div>
    <div class="formfield"><div class="forminput"><input value="11" type="hidden" name="wettbewerbangebotForm.saisonId"/><div class="dropdowncontent">
    <h2>TOP</h2><div class="menu"><a data-saisonid="11" data-liganame="Erste Liga" href="?saisonId=11">Erste Liga</a></div>
    <h2>Pokal</h2><div class="menu"><a data-saisonid="11" data-liganame="Erste Liga" href="?saisonId=11">Erste Liga</a>
    <a data-saisonid="22" data-liganame="" href="?saisonId=22">Pokal 26/27 </a></div></div></div></div></div>
    <div class="formrow"><div class="formlabel"><label for="name">Name des Tippspiels</label></div><div class="formfield">
    <input id="name" name="name" type="text" value="" maxlength="30"/><div class="messagebox errors ${if (nameError == null) "hidden" else ""}"><span>${nameError.orEmpty()}</span></div></div></div>
    <div class="formrow"><div class="formlabel"><label for="tippername">Tippername</label></div><input id="tippername" name="tippername" type="text" value=""/></div>
    <button name="submitbutton" type="submit">Starten</button></form>""",
)

internal const val JOIN_FORM = """<p>Willkommen!</p><form action="mitgliedwerden" method="post"><input type="hidden" name="step" value="1"/>
    <div class="formrow"><div class="formlabel">Tippername</div><input name="tippername" type="text" value=""/></div>
    <div class="formrow"><div class="formlabel">Kennwort</div><input name="kennwort" type="text" value=""/></div><button name="submitbutton">Los</button></form>"""

internal const val SEARCH_HTML = """<div class="pagecontent"><form id="tipprundeSuchenForm" action="/info/tippspiel/suchen" method="post">
    <input id="name" name="name" type="text" value=""/><button name="submitbutton">zum Tippspiel</button></form>
    <div class="messagebox notice"><p>Name unbekannt?</p></div></div>"""

internal fun openHtml(vararg slugs: String, next: String? = null) = content(
    slugs.joinToString("") {
        """<a class="iconbox" href="/$it/"><div class="iconbox-title"><b>Runde $it</b></div><div class="iconbox-subtitle">Kurz</div>
        <div class="iconbox-article"> Lang <strong>und</strong> breit </div></a>"""
    } + (next?.let { """<a class="next enabled" href="$it">weiter</a>""" } ?: """<a class="next disabled" href="">weiter</a>"""),
)

/** Kicktipp with the [groups] of a user, slug to name. */
internal class FakeGroupPages(val groups: MutableMap<String, String> = mutableMapOf("alt" to "Alt")) {
    /** By path. A page that starts with "->" redirects. */
    val pages = mutableMapOf(
        "/info/tippspiel/anlegen" to createHtml(),
        "/info/tippspiel/suchen" to SEARCH_HTML,
        "/info/tippspiel/offen/" to openHtml("eins", "zwei", next = "2"),
        "/info/tippspiel/offen/2" to openHtml("zwei", "drei"),
        "/neu/mitgliedwerden" to content(JOIN_FORM, "Neue Freunde"),
        "/neu/" to content("Hallo"),
    )

    /** What happens when a form is sent. */
    var onPost: (path: String, fields: Parameters) -> String = { _, _ -> error("Nothing may be sent") }
    val sent = mutableListOf<Parameters>()
    var isOffline = false

    val repository = GroupsRepository(
        KicktippHttp(
            HttpClient(
                MockEngine { request ->
                    if (isOffline) error("offline")
                    val path = request.url.encodedPathAndQuery
                    val answer = if (request.method == HttpMethod.Post) {
                        val fields = parseQueryString(request.body.toByteArray().decodeToString())
                        sent += fields
                        onPost(path, fields)
                    } else if (path == "/info/profil/meinetipprunden") {
                        pages[path]
                            ?: content(groups.entries.joinToString("") { (slug, name) -> """<a href="/$slug/">$name</a>""" } + """<a href="/info/">Info</a>""")
                    } else {
                        pages[path]
                    }
                    when {
                        answer == null -> respond("", HttpStatusCode.NotFound)
                        answer.startsWith("->") -> respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, answer.drop(2)))
                        else -> respond(answer)
                    }
                },
            ) { followRedirects = false },
        ) { "" },
    )
}
