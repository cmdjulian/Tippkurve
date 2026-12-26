package io.github.cmdjulian.tippkurve.admin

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
import kotlinx.coroutines.job
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val ADMIN = "/runde/spielleiter/"

class AdminAreaTest {
    /** A small Kicktipp that stores a headline and whether there is a chat. */
    private class Site {
        val requests = mutableListOf<String>()
        val sent = mutableListOf<Parameters>()
        var headline = "Alt"
        var hasChat = true
        var ignoresChanges = false
        var answer: String? = null
        var redirect: String? = null
        var status = HttpStatusCode.OK
        val pages = mutableMapOf<String, String>()
        val redirects = mutableMapOf<String, String>()

        fun settings() = """<form id="f" action="grundeinstellungen" method="post"><div class="formrow"><div class="formlabel">Schlagzeile</div>
            <div class="formfield"><input name="headline" type="text" value="$headline"/></div></div>
            <div class="formrow"><div class="formlabel">Chat</div><div class="formfield"><div class="forminput">
            <input type="checkbox" name="chat" value="true" ${if (hasChat) "checked=\"checked\"" else ""}/></div>
            <div class="formhelp">Ohne Chat werden alle Nachrichten gelöscht.</div></div></div>
            <button name="save">Speichern</button></form>"""

        private fun html(content: String) = """<div class="pagetitle">Titel</div><div class="pagecontent">$content</div>"""

        val http = KicktippHttp(
            HttpClient(
                MockEngine { request ->
                    val path = request.url.encodedPathAndQuery
                    requests += "${request.method.value} $path"
                    val target = redirects[path] ?: redirect.takeIf { request.method == HttpMethod.Post }
                    when {
                        status != HttpStatusCode.OK -> respond("", status)

                        request.method == HttpMethod.Post -> {
                            val fields = parseQueryString(request.body.toByteArray().decodeToString())
                            sent += fields
                            if (!ignoresChanges && "headline" in fields) {
                                headline = fields["headline"].orEmpty()
                                hasChat = "chat" in fields
                            }
                            if (target != null) {
                                respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, target))
                            } else {
                                respond(html(answer ?: settings()))
                            }
                        }

                        target != null -> respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, target))

                        else -> respond(html(pages[path.removePrefix(ADMIN)] ?: settings()))
                    }
                },
            ) { followRedirects = false },
        ) { "" }

        fun count(page: String) = requests.count { it == "GET $ADMIN$page" }
    }

    private val site = Site()

    private fun TestScope.area() = AdminArea(this, "runde", "Meine Runde", AdminRepository("runde", site.http))

    private suspend fun TestScope.idle() = coroutineContext.job.children.toList().forEach { it.join() }

    private suspend fun TestScope.opened(page: String, risk: Risk = Risk.None): AdminArea = area().also {
        it.refresh()
        idle()
        it.open(AdminLink("Seite", ADMIN + page, risk))
        if (risk != Risk.None) it.answer(isConfirmed = true)
        idle()
    }

    private val AdminArea.form get() = assertNotNull(state.value.visit.page).forms.single()

    @Test
    fun savesAndChecksWhatKicktippStored(): Unit = runTest {
        val area = opened("grundeinstellungen")
        area.edit(area.form, "headline", listOf("Neu"))
        assertEquals(1, area.state.value.changes)
        // What somebody else has changed in the meantime stays.
        site.hasChat = false
        area.save()
        idle()
        assertEquals("Neu" to null, site.sent.single().let { it["headline"] to it["chat"] })
        assertEquals(AdminMessage("Gespeichert.", NoticeKind.Success), area.state.value.message)
        assertEquals(0, area.state.value.changes)
        assertEquals("Neu", area.form.field("headline")?.value)
        area.dismissMessage()
        assertNull(area.state.value.message)
    }

    @Test
    fun neverReportsSuccessIfNothingWasStored(): Unit = runTest {
        val area = opened("grundeinstellungen")
        site.ignoresChanges = true
        area.edit(area.form, "headline", listOf("Neu"))
        area.save()
        idle()
        assertEquals(AdminMessage("Kicktipp hat nicht übernommen: Schlagzeile", NoticeKind.Error), area.state.value.message)
        assertEquals(listOf("Neu"), area.state.value.visit.drafts["f"]?.get("headline"))
    }

    @Test
    fun showsWhatIsWrongAtTheField(): Unit = runTest {
        val area = opened("grundeinstellungen")
        site.ignoresChanges = true
        site.answer = """<form id="f" method="post"><div class="formrow"><div class="formlabel">Schlagzeile</div><div class="formfield">
            <input name="headline" value="Neu"/><div class="messagebox errors">Zu lang</div></div></div><button>Speichern</button></form>"""
        area.edit(area.form, "headline", listOf("Neu"))
        area.save()
        idle()
        assertEquals(mapOf("headline" to "Zu lang"), area.state.value.fieldErrors)
        assertEquals(NoticeKind.Error, area.state.value.message?.kind)
        area.edit(area.form, "headline", listOf("Kurz"))
        assertEquals(emptyMap(), area.state.value.fieldErrors)
    }

    @Test
    fun keepsChangesIfSendingFails(): Unit = runTest {
        val area = opened("grundeinstellungen")
        area.edit(area.form, "headline", listOf("Neu"))
        site.status = HttpStatusCode.ServiceUnavailable
        area.save()
        idle()
        assertEquals(1, area.state.value.changes)
        assertEquals(NoticeKind.Error, area.state.value.message?.kind)
        assertFalse(area.state.value.isSending)
        area.refresh()
        idle()
        assertNotNull(area.state.value.error)
        site.status = HttpStatusCode.OK
        area.retry()
        idle()
        assertNull(area.state.value.error)
        assertEquals(1, area.state.value.changes)
    }

    @Test
    fun asksBeforeSomethingGetsLost(): Unit = runTest {
        val area = opened("grundeinstellungen")
        area.edit(area.form, "chat", emptyList())
        area.save()
        assertEquals(listOf("Chat: Ohne Chat werden alle Nachrichten gelöscht."), area.state.value.question?.items)
        area.answer(isConfirmed = false)
        idle()
        assertEquals(emptyList(), site.sent)
        area.save()
        area.answer(isConfirmed = true)
        idle()
        assertFalse(site.hasChat)
    }

    @Test
    fun undoingAChangeLeavesNothingToSave(): Unit = runTest {
        val area = opened("grundeinstellungen")
        area.edit(area.form, "headline", listOf("Neu"))
        area.edit(area.form, "headline", listOf("Alt"))
        area.edit(area.form, "unknown", listOf("Alt"))
        assertEquals(0, area.state.value.changes)
        area.save()
        idle()
        assertEquals(emptyList(), site.sent)
    }

    @Test
    fun asksBeforeChangesAreLeft(): Unit = runTest {
        val area = opened("grundeinstellungen")
        assertFalse(area.leave {})
        area.edit(area.form, "headline", listOf("Neu"))
        var hasLeft = false
        assertTrue(area.leave { hasLeft = true })
        area.answer(isConfirmed = false)
        assertFalse(hasLeft)
        assertTrue(area.back())
        assertEquals("Änderungen verwerfen?", area.state.value.question?.title)
        area.answer(isConfirmed = true)
        idle()
        assertTrue(area.state.value.isOverview)
        assertFalse(area.back())
    }

    @Test
    fun followsRiskyLinksOnlyOncePerConfirmation(): Unit = runTest {
        val area = area()
        area.open(AdminLink("Regel entfernen", ADMIN + "regelentfernen", Risk.Destructive, subject = "2 - 4 Punkte"))
        assertEquals(listOf("2 - 4 Punkte (Meine Runde)"), area.state.value.question?.items)
        area.answer(isConfirmed = false)
        idle()
        assertEquals(0, site.count("regelentfernen"))

        site.status = HttpStatusCode.ServiceUnavailable
        area.open(AdminLink("Regel entfernen", ADMIN + "regelentfernen", Risk.Destructive))
        area.answer(isConfirmed = true)
        idle()
        area.refresh()
        idle()
        assertEquals(1, site.count("regelentfernen"))
        area.retry()
        assertEquals("Noch einmal", area.state.value.question?.confirm)
        area.answer(isConfirmed = true)
        idle()
        assertEquals(2, site.count("regelentfernen"))
    }

    @Test
    fun goingBackDoesNotRepeatARiskyLink(): Unit = runTest {
        val area = opened("antragannehmen", Risk.Unknown)
        area.open(AdminLink("Chats", ADMIN + "chats"))
        idle()
        area.back()
        idle()
        assertEquals(1, site.count("antragannehmen"))
        assertNotNull(area.state.value.visit.page)
    }

    @Test
    fun loadsTheListAgainThatARiskyLinkLedTo(): Unit = runTest {
        site.redirects[ADMIN + "antragannehmen"] = ADMIN + "mitgliederliste"
        val area = opened("antragannehmen", Risk.Unknown)
        area.refresh()
        idle()
        assertEquals(1, site.count("antragannehmen"))
        assertEquals(2, site.count("mitgliederliste"))
    }

    @Test
    fun savingBehindARiskyLinkDoesNotRepeatIt(): Unit = runTest {
        val area = opened("antragannehmen", Risk.Unknown)
        area.edit(area.form, "headline", listOf("Neu"))
        area.save()
        idle()
        assertEquals("Neu", site.headline)
        assertEquals(1, site.count("antragannehmen"))
        assertNotNull(area.state.value.message)
    }

    @Test
    fun namesWhoWillBeRemoved(): Unit = runTest {
        site.pages["mitgliedentfernen"] = """<form action="mitgliedentfernen" method="post"><table><thead><tr><th></th><th>Name</th></tr></thead><tbody>
            <tr><td><input type="checkbox" name="ids" value="1"/></td><td>Anna</td></tr>
            <tr><td><input type="checkbox" name="ids" value="2"/></td><td>Ben</td></tr></tbody></table><button name="go">Entfernen</button></form>"""
        site.answer = """<div class="messagebox success">Entfernt</div>"""
        val area = opened("mitgliedentfernen", Risk.Destructive)
        area.edit(area.form, "ids", listOf("2"))
        area.press(area.form, area.form.form.buttons.single())
        assertEquals(listOf("Meine Runde", "Ben"), area.state.value.question?.items)
        assertEquals(true, area.state.value.question?.isDestructive)
        area.answer(isConfirmed = true)
        idle()
        assertEquals("2", site.sent.single()["ids"])
        assertEquals(AdminMessage("Entfernt", NoticeKind.Success), area.state.value.message)
        // The answer cannot be loaded again.
        val before = site.requests.size
        area.refresh()
        area.retry()
        idle()
        assertEquals(before, site.requests.size)
    }

    @Test
    fun createsAndReturnsToTheList(): Unit = runTest {
        site.pages["mitgliedanlegen"] = """<form action="mitgliedanlegen" method="post"><input name="name" value=""/><button>Anlegen</button></form>"""
        site.pages["mitgliederliste"] = "<p>Liste</p>"
        site.redirect = ADMIN + "mitgliederliste"
        val area = opened("mitgliederliste")
        area.open(AdminLink("Neu", ADMIN + "mitgliedanlegen"))
        idle()
        area.edit(area.form, "name", listOf("Cleo"))
        area.press(area.form, area.form.form.buttons.single())
        assertEquals(false, area.state.value.question?.isDestructive)
        area.answer(isConfirmed = true)
        idle()
        assertEquals("Cleo", site.sent.single()["name"])
        assertEquals(2, area.state.value.visits.size)
        assertEquals("Abgeschickt. Das ist jetzt der Stand bei Kicktipp.", area.state.value.message?.text)
    }

    @Test
    fun keepsWhatWasTypedIfKicktippRejectsIt(): Unit = runTest {
        val form = """<form action="mitgliedanlegen" method="post"><input name="name" value=""/><button>Anlegen</button></form>"""
        site.pages["mitgliedanlegen"] = form
        site.answer = """<div class="messagebox errors">Name vergeben</div>$form"""
        val area = opened("mitgliedanlegen")
        area.edit(area.form, "name", listOf("Anna"))
        area.press(area.form, area.form.form.buttons.single())
        area.answer(isConfirmed = true)
        idle()
        assertEquals(AdminMessage("Name vergeben", NoticeKind.Error), area.state.value.message)
        assertEquals(listOf("Anna"), area.state.value.visit.drafts.values.single()["name"])
        site.answer = form
        area.press(area.form, area.form.form.buttons.single())
        area.answer(isConfirmed = true)
        idle()
        assertEquals("Kicktipp zeigt das Formular noch einmal. Prüfe, ob alles stimmt.", area.state.value.message?.text)
    }

    @Test
    fun tellsThatTheGroupHasMoved(): Unit = runTest {
        site.pages["tipprundenameaendern"] =
            """<form action="tipprundenameaendern" method="post"><input name="name" value="a"/><button>Ändern</button></form>"""
        site.redirect = "/neu/spielleiter/"
        val area = opened("tipprundenameaendern")
        area.edit(area.form, "name", listOf("neu"))
        area.save()
        assertNotNull(area.state.value.question)
        area.answer(isConfirmed = true)
        idle()
        assertTrue(area.state.value.isOverview)
        assertEquals("Abgeschickt. Die Runde hat jetzt eine neue Adresse. Wähle sie neu aus.", area.state.value.message?.text)
    }

    @Test
    fun asksToSignInAgain(): Unit = runTest {
        site.redirects[ADMIN] = "/info/profil/login"
        val area = area()
        area.refresh()
        idle()
        assertTrue(area.state.value.isSessionExpired)
        area.sessionHandled()
        assertFalse(area.state.value.isSessionExpired)
    }

    @Test
    fun neverLeavesTheAdminArea(): Unit = runTest {
        val repository = AdminRepository("runde", site.http)
        assertFailsWith<LeftAdminArea> { repository.open("/runde/tippabgabe") }
        assertEquals(emptyList(), site.requests)
        val form = repository.open(ADMIN).forms.single().form
        assertFailsWith<LeftAdminArea> { repository.send(form.copy(action = "/profil"), emptyMap(), null) }
        assertFailsWith<FormChanged> { repository.send(form, mapOf("other" to listOf("1")), null) }
        assertEquals(emptyList(), site.sent)
        val area = area()
        area.open(AdminLink("Extern", "https://example.org", isExternal = true))
        assertTrue(area.state.value.isOverview)
    }

    @Test
    fun closesTheArchiveAgain(): Unit = runTest {
        val area = area()
        area.open(AdminLink("Alte Saison", ADMIN + "tippsaisonaendern?tippsaisonId=1", isArchive = true))
        idle()
        assertEquals("GET /runde/gesamtuebersicht?archivClose=true", site.requests.last())
        // An archived season only leads to its own pages.
        area.open(AdminLink("Regeln", ADMIN + "spielregel"), inPlace = true)
        idle()
        assertEquals("GET /runde/gesamtuebersicht?archivClose=true", site.requests.last())
        assertEquals(2, area.state.value.visits.size)
    }

    @Test
    fun completesTheSearchForMembers(): Unit = runTest {
        fun rows(count: Int, row: (Int) -> String) = (1..count).joinToString("", transform = row)
        site.pages["tippsnachtragen"] = """<form><input name="q"/><div class="searchbox">""" +
            rows(20) { """<div class="resultrow"><a href="tippsnachtragen?tipperId=$it&amp;tippsaisonId=7">Mitglied $it</a></div>""" } + "</div></form>"
        site.pages["mitgliederliste?tippsaisonId=7"] = "<table><thead><tr><th>Name</th></tr></thead><tbody>" +
            rows(25) { """<tr data-url="mitgliedanzeigen?tipperId=$it"><td>Mitglied $it</td></tr>""" } + "</tbody></table>"
        val links =
            AdminRepository("runde", site.http).open(ADMIN + "tippsnachtragen").forms.single().content.filterIsInstance<AdminBlock.Links>().single().links
        assertEquals(25, links.size)
        assertEquals(AdminLink("Mitglied 25", ADMIN + "tippsnachtragen?tipperId=25&tippsaisonId=7", subject = "Mitglied 25"), links.last())
    }

    @Test
    fun onlyAsksForWhatAChoiceNeeds(): Unit = runTest {
        site.pages["anmeldung"] = """<form action="anmeldung" method="post"><div class="formrow"><div class="formlabel">Anmeldung</div><div class="formfield">
            <div class="forminput"><input id="a" name="join" type="radio" value="all" checked="checked"/><label for="a">Alle</label></div>
            <div class="forminput"><input id="b" name="join" type="radio" value="password"/><label for="b">Kennwort</label>
            <input name="password" value="" disabled="disabled"/></div></div></div><button>Speichern</button></form>"""
        val area = opened("anmeldung")
        val form = area.form
        assertEquals(emptyMap(), form.effective(emptyMap()))
        assertEquals(mapOf("join" to listOf("password"), "password" to listOf("")), form.effective(mapOf("join" to listOf("password"))))
        assertEquals(emptyMap(), form.effective(mapOf("password" to listOf("tor"))))
    }
}
