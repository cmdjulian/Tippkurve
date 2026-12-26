package io.github.cmdjulian.tippkurve.kicktipp

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.http.parseQueryString
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SaveTipsTest {
    /** Behaves like Kicktipp. Returns the stored tips by field name. */
    private class Site(var fields: Map<String, String>, val ignoresChanges: Boolean = false) {
        val posts = mutableListOf<Map<String, String>>()
        val client = HttpClient(
            MockEngine { request ->
                if (request.method == HttpMethod.Post) {
                    val form = parseQueryString(request.body.toByteArray().decodeToString())
                    posts += form.names().associateWith { form[it].orEmpty() }
                    if (!ignoresChanges) fields = fields.mapValues { (name, value) -> form[name] ?: value }
                    respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "/runde/tippabgabe?spieltagIndex=15"))
                } else {
                    respond(page())
                }
            },
        ) { followRedirects = false }
        val repository = WebKicktippRepository(KicktippHttp(client) { "login=x" })

        private fun page() = """<form id="tippabgabeForm" action="/runde/tippabgabe" method="post">
            <input type="hidden" name="tipperId" value="7"/><input type="hidden" name="spieltagIndex" value="15"/>
            <table id="tippabgabeSpiele"><tbody>${listOf("1", "2").joinToString("") { row(it) }}
            <tr><td></td><td>Bremen</td><td>Köln</td><td class="nichttippbar">1:0</td></tr></tbody></table>
            <button type="submit" name="submitbutton">Tipps speichern</button></form>"""

        private fun row(id: String): String {
            val inputs = listOf("heimTipp", "gastTipp").joinToString("") {
                val name = "spieltippForms[$id].$it"
                """<input id="spieltippForms_${id}_$it" name="$name" type="text" value="${fields[name].orEmpty()}"/>"""
            }
            return """<tr><td>08.01.27 20:30</td><td>Heim $id</td><td>Gast $id</td><td>
                <input type="hidden" name="spieltippForms[$id].tippAbgegeben" value="true"/>$inputs</td></tr>"""
        }
    }

    private fun stored(vararg tips: Pair<String, String>) = listOf("1", "2").flatMap { id ->
        val goals = tips.toMap()[id]?.split(':') ?: listOf("", "")
        listOf("spieltippForms[$id].heimTipp" to goals[0], "spieltippForms[$id].gastTipp" to goals[1])
    }.toMap()

    @Test
    fun savesOnlyWhatChanged(): Unit = runTest {
        val site = Site(stored("2" to "3:0"))

        val saved = site.repository.saveTips("runde", 15, mapOf("1" to Score(2, 1)))

        assertEquals(listOf(Score(2, 1), Score(3, 0), Score(1, 0)), saved.tips.map(OwnTip::tip))
        assertEquals(listOf("1", "2", null), saved.tips.map(OwnTip::id))
        val sent = site.posts.single()
        assertEquals(stored("1" to "2:1", "2" to "3:0"), sent.filterKeys { it.endsWith("mTipp") || it.endsWith("tTipp") })
        assertEquals("7", sent["tipperId"])
        assertEquals("true", sent["spieltippForms[1].tippAbgegeben"])
        assertTrue("submitbutton" in sent)
    }

    @Test
    fun deletesTips(): Unit = runTest {
        val site = Site(stored("1" to "2:1", "2" to "3:0"))
        val saved = site.repository.saveTips("runde", 15, mapOf("1" to null))
        assertEquals(listOf(null, Score(3, 0), Score(1, 0)), saved.tips.map(OwnTip::tip))
    }

    @Test
    fun sendsNothingAfterTheDeadline(): Unit = runTest {
        val site = Site(stored())
        assertFailsWith<KicktippException.TipsClosed> {
            site.repository.saveTips("runde", 15, mapOf("1" to Score(2, 1), "3" to Score(0, 0)))
        }
        assertTrue(site.posts.isEmpty())
    }

    @Test
    fun noticesTipsThatWereNotStored(): Unit = runTest {
        val site = Site(stored(), ignoresChanges = true)
        assertFailsWith<KicktippException.TipsNotSaved> {
            site.repository.saveTips("runde", 15, mapOf("1" to Score(2, 1)))
        }
    }

    @Test
    fun neverSendsAnotherMatchday(): Unit = runTest {
        val site = Site(stored())
        assertFailsWith<KicktippException.UnexpectedPage> {
            site.repository.saveTips("runde", 16, mapOf("1" to Score(2, 1)))
        }
        assertTrue(site.posts.isEmpty())
    }

    @Test
    fun knowsTheAdminOfAGroupWithoutMatches(): Unit = runTest {
        fun repository(menu: String) =
            WebKicktippRepository(KicktippHttp(HttpClient(MockEngine { respond("""<nav>$menu</nav><input name="spieltagIndex" value="1"/>""") })) { "" })
        assertEquals(true, repository("""<a href="/runde/spielleiter/">Spielleiter</a>""").ownTips("runde").isAdmin)
        assertEquals(false, repository("""<a href="/runde/tabellen">Tabelle</a>""").ownTips("runde").isAdmin)
    }
}
