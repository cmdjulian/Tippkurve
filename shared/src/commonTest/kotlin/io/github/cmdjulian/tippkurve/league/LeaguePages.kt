package io.github.cmdjulian.tippkurve.league

import io.github.cmdjulian.tippkurve.kicktipp.KicktippHttp
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.http.isSuccess
import kotlinx.coroutines.CompletableDeferred

/** Kicktipp with the given pages, shortened from real ones, by path. Everything else does not exist. */
internal class FakePages(vararg pages: Pair<String, String>) {
    val pages = pages.toMap().toMutableMap()
    val requests = mutableListOf<String>()
    var loggedIn = true

    /** What closing an archived season answers. */
    var closing = HttpStatusCode.OK
    var onClose: suspend () -> Unit = {}
    val closed = CompletableDeferred<Unit>()

    val http = KicktippHttp(
        HttpClient(
            MockEngine { request ->
                val path = request.url.encodedPathAndQuery
                requests += path
                when {
                    !loggedIn -> respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "/info/profil/login"))

                    "archivClose" in path -> {
                        onClose()
                        respond("", closing).also { if (!closing.isSuccess()) closed.complete(Unit) }
                    }

                    else -> this@FakePages.pages[path]?.let { respond(it) } ?: respond("", HttpStatusCode.NotFound)
                }
            },
        ) { followRedirects = false },
    ) { "" }
}

private fun content(html: String) = """<div id="kicktipp-content"><div class="pagetitle">Titel</div><div class="pagecontent">$html</div></div>"""

private fun matchdayMenu(matchday: Int): String {
    val links = (1..3).joinToString("") {
        """<div class="level0 active-${it == matchday}"><a href="/runde/tippspielplan?tippsaisonId=5&amp;spieltagIndex=$it">$it. Spieltag</a></div>"""
    }
    return """<div class="dropdowncontent"><div class="menu"><div class="level0 active-false bonusoption">
        <a href="/runde/tippspielplan?tippsaisonId=5&amp;bonus=true&amp;spieltagIndex=$matchday">Bonus</a></div>$links</div></div>"""
}

internal fun result(home: String, away: String, state: String = "", note: String = "") =
    """<span class="kicktipp-ergebnis"><span class="kicktipp-abschnitt $state"><span class="kicktipp-heim">$home</span><span>:</span>
        <span class="kicktipp-gast">$away</span></span>$note</span>"""

internal fun fixturesPage(matchday: Int, rows: List<List<String>>, extraColumn: Boolean = false): String {
    val names = listOf("termin", "tipptermin", "heim", "gast") + (if (extraColumn) listOf("gruppe") else emptyList()) + listOf("ergebnis", "punkteregel")
    return content(
        matchdayMenu(matchday) +
            """<table id="spiele"><thead><tr>${names.joinToString("") { """<th name="$it">${it.replaceFirstChar(Char::uppercase)}</th>""" }}
            </tr></thead><tbody>${rows.joinToString("") { row -> "<tr>" + row.joinToString("") { "<td>$it</td>" } + "</tr>" }}</tbody></table>""",
    )
}

internal fun matchdayPage(matchday: Int, isFinished: Boolean): String {
    val result = if (isFinished) result("2", "1", "kicktipp-abpfiff") else result("-", "-")
    return fixturesPage(matchday, listOf(listOf("0$matchday.01.27 15:30", "0$matchday.01.27 15:30", "Nordstadt", "Südheim", result, "2 - 4 Punkte")))
}

internal val bonusPage = content(matchdayMenu(2).replace("active-true", "active-false").replace("active-false bonusoption", "active-true bonusoption"))

internal fun teamTable(vararg rows: String) =
    """<table class="sporttabelle"><thead><tr><th colspan="2" class="mannschaft"></th><th>Sp</th><th>Pkt</th><th>Tore</th>
    <th>Diff</th></tr></thead><tbody>${rows.joinToString("") { "<tr>$it</tr>" }}</tbody></table>"""

internal fun teamRow(position: String, team: String, points: Int) =
    """<td>$position</td><td class="mannschaft"><div><span></span>$team</div></td><td>4</td><td>$points</td><td>7:3</td><td>4</td>"""

internal fun tablesPage(option: String, tables: String, competition: Int = 1): String {
    val competitions = listOf(1 to "Liga", 2 to "Pokal").joinToString("") { (id, name) ->
        """<div class="tab active-${id == competition}"><a href="/runde/tabellen?saisonId=$id">$name</a></div>"""
    }
    val options = listOf("gesamt" to "Gesamt", "heim" to "Heim").joinToString("") { (value, name) ->
        """<div class="item active-${value == option}"><a href="/runde/tabellen?saisonId=$competition&option=$value">$name</a></div>"""
    }
    return content(
        """<div class="tabs">$competitions<div class="optiontab"></div><div class="optionoverlay"><div class="optioncontent">$options</div></div></div>$tables
            <div class="menu noprint"><a href="/runde/tabellen?tippsaisonId=4">Archivierte Tippsaisons</a></div>""",
    )
}

internal val rulesPage = content(
    """<h2>Tippmodus</h2><p>Es wird das <b>genaue Ergebnis</b> getippt.</p><h2>Leer</h2>
        <h2>Tippabgaberegel: 0 Minuten Vorlaufzeit</h2><p>Die Tippzeit endet 0 Minuten<br>vor dem Termin.</p><ul><li>Immer</li></ul>
        <h2>Punkteregel: 4 Punkte</h2><div><p><b>Punkte pro richtiger Antwort: 4</b></p></div>
        <h2>Punkteregel: 2 - 4 Punkte</h2><div><table><thead><tr><th></th><th>Tendenz</th><th>Tordifferenz</th><th>Ergebnis</th></tr></thead>
        <tbody><tr><td><b>Sieg</b></td><td>2</td><td>3</td><td>4</td></tr><tr><td><b>Unentschieden</b></td><td>2</td><td>-</td><td>4</td></tr></tbody></table></div>
        <div class="menu"><div><a href="/runde/punkteregelerklaerung/7">Allgemeine Erklärung und Beispiele</a></div></div>
        <div class="menu noprint"><a href="/runde/spielregeln?tippsaisonId=4">Archivierte Tippsaisons</a></div>""",
)

internal val explanationPage = content("<p>So geht es.</p><table><tr><td>2:1</td><td>4</td></tr><tr><td colspan=\"2\">Summe</td></tr></table>")
