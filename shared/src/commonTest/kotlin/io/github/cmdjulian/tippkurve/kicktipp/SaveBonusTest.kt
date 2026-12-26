package io.github.cmdjulian.tippkurve.kicktipp

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpMethod
import io.ktor.http.parseQueryString
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SaveBonusTest {
    private val champion = "fragetippForms[10].antwortIds[71]"
    private val first = "fragetippForms[20].antwortIds[72]"
    private val second = "fragetippForms[20].antwortIds[73]"
    private val answers = mutableMapOf(champion to "-1", first to "5", second to "-1")
    private var posts = 0

    private val repository = WebKicktippRepository(
        KicktippHttp(
            HttpClient(
                MockEngine { request ->
                    if (request.method == HttpMethod.Post) {
                        posts++
                        val form = parseQueryString(request.body.toByteArray().decodeToString())
                        assertEquals("true", form["bonus"])
                        assertEquals("true", form["fragetippForms[10].tippAbgegeben"])
                        answers.keys.toList().forEach { answers[it] = form[it]!! }
                    }
                    respond(page())
                },
            ),
        ) { "" },
    )

    private fun select(name: String) = listOf("-1" to "-- Nicht getippt --", "5" to "Bremen", "6" to "Köln")
        .joinToString("", """<div class="selecticon"><select name="$name">""", "</select></div>") { (value, text) ->
            """<option value="$value"${if (answers[name] == value) """ selected="selected"""" else ""}>$text</option>"""
        }

    /** Taken from Kicktipp, for a group that also shows the points of every question. */
    private fun page() = """<form id="tippabgabeForm" action="/runde/tippabgabe" method="post">
        <input type="hidden" name="spieltagIndex" value="1"/><input type="hidden" name="bonus" value="true"/>
        <table id="tippabgabeFragen"><tbody>
        <tr><td>11.06.26 21:00</td><td>Meister?</td><td>8 Punkte</td><td class="kicktipp-tippabgabe">
            <input type="hidden" name="fragetippForms[10].tippAbgegeben" value="true"/>${select(champion)}</td></tr>
        <tr><td></td><td>Absteiger?</td><td>1 Punkt</td><td class="kicktipp-tippabgabe">${select(first)}${select(second)}</td></tr>
        <tr><td></td><td>Vorbei?</td><td>1 Punkt</td><td><div class="nichttippbar"><div class="antwort">Köln</div></div></td></tr>
        </tbody></table><button type="submit" name="submitbutton">Tipps speichern</button></form>"""

    @Test
    fun readsChoicesNextToAnExtraColumn() {
        val tips = KicktippParser.ownBonusTips(page())
        assertEquals(listOf(emptyList(), listOf("Bremen"), listOf("Köln")), tips.map(OwnBonusTip::answers))
        assertEquals(listOf(1, 2, 1), tips.map(OwnBonusTip::slots))
        assertEquals(listOf(true, true, false), tips.map(OwnBonusTip::editable))
        assertEquals(listOf("Bremen", "Köln"), tips[0].choices.single().options.map(BonusOption::text))
    }

    @Test
    fun savesAndDeletesAnswers(): Unit = runTest {
        val saved = repository.saveBonusTips("runde", mapOf(champion to "6", first to null))
        assertEquals(listOf(listOf("Köln"), emptyList(), listOf("Köln")), saved.map(OwnBonusTip::answers))
        assertEquals(mapOf(champion to "6", first to "-1", second to "-1"), answers.toMap())
    }

    @Test
    fun neverSendsAnUnknownAnswer(): Unit = runTest {
        assertFailsWith<KicktippException.TipsClosed> { repository.saveBonusTips("runde", mapOf(champion to "99")) }
        assertEquals(0, posts)
    }
}
