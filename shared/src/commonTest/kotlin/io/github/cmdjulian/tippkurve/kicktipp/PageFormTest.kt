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
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class PageFormTest {
    /** Shortened from Kicktipp's settings for new members. */
    private val html = """<div class="pagecontent"><form id="settings" action="settings" method="post">
        <input type="hidden" name="season" value="7"/>
        <div class="formrow"><div class="formlabel"><label for="join">Anmeldung</label></div><div class="formfield">
        <div class="forminput"><div class="forminput"><p><input id="joinAll" name="join" type="radio" value="all" checked="checked"/>
        <label for="joinAll">Jedermann</label></p></div><div class="formhelp">Am einfachsten</div>
        <div class="forminput"><p><input id="joinPassword" name="join" type="radio" value="password"/><label for="joinPassword">Kennwort</label></p>
        <p><input name="password" type="text" value="" maxlength="20" disabled="disabled"/></p></div></div></div></div>
        <div class="formrow"><div class="formlabel">Freunde</div><div class="formfield"><div class="forminput">
        <input id="invite" name="invite" type="checkbox" value="true" checked="checked"/><input type="hidden" name="_invite" value="on"/>
        <label for="invite">aktiv</label></div><div class="formhelp">Mitglieder laden ein</div></div></div>
        <select name="size"><option value="1">Klein</option><option value="2" selected="selected">Groß</option></select>
        <textarea name="text"> Hallo </textarea><input name="days" inputmode="numeric" value="3"/>
        <button name="save" type="submit">Speichern</button><button name="delete" type="submit">Löschen</button></form></div>"""
    private val form = PageFormParser.forms(html, "/runde/admin/settings?x=1").single()

    @Test
    fun readsFieldsWithTheirLabels() {
        assertEquals("/runde/admin/settings", form.action)
        assertEquals(listOf("join", "password", "invite", "size", "text", "days"), form.fields.map(FormField::name))
        val (join, password, invite, size, text) = form.fields
        assertEquals("Anmeldung", join.label)
        assertEquals(listOf(FieldOption("all", "Jedermann", "Am einfachsten"), FieldOption("password", "Kennwort")), join.options)
        assertEquals(false, password.isEnabled)
        assertEquals(20, password.maxLength)
        assertEquals("Mitglieder laden ein", invite.help)
        assertEquals(listOf("2"), size.values)
        assertEquals("Hallo", text.value)
        assertEquals(true, form.fields.last().isNumber)
    }

    @Test
    fun explainsAnOptionOnlyOnce() {
        val row = """<form id="f"><div class="formrow"><div class="formlabel">Art</div><div class="formfield">
            <div class="forminput"><input name="kind" type="radio" value="a"/></div><div class="formhelp">Nur für dich</div>
            <div class="forminput"><input name="kind" type="radio" value="b"/></div><div class="formhelp">Für alle</div>
            <div class="note"></div><div class="formhelp">Später änderbar</div></div></div></form>"""
        val field = PageFormParser.form(row, "f", "/a")?.fields?.single()
        assertEquals(listOf("Nur für dich", "Für alle"), field?.options?.map(FieldOption::help))
        assertEquals("Später änderbar", field?.help)
    }

    @Test
    fun sendsWhatABrowserWould() {
        val unchanged = listOf("season" to "7", "_invite" to "on", "join" to "all", "invite" to "true", "size" to "2", "text" to "Hallo", "days" to "3")
        assertEquals(unchanged + ("save" to ""), form.filledIn(emptyMap()))
        val changed = form.filledIn(mapOf("invite" to emptyList(), "join" to listOf("password"), "password" to listOf("tor")), form.buttons.last())
        assertEquals(null, changed?.toMap()?.get("invite"))
        assertEquals("tor", changed?.toMap()?.get("password"))
        assertEquals("" to null, changed?.toMap()?.let { it["delete"] to it["save"] })
    }

    @Test
    fun neverSendsWhatKicktippDidNotOffer() {
        assertNull(form.filledIn(mapOf("size" to listOf("3"))))
        assertNull(form.filledIn(mapOf("unknown" to listOf("3"))))
    }

    @Test
    fun resolvesLinksLikeABrowser() {
        assertEquals("/a/c?d=1", PageFormParser.resolve("c?d=1", "/a/b?x=/y"))
        assertEquals("/a/b?d=1", PageFormParser.resolve("?d=1", "/a/b?x=1"))
        assertEquals("/a/b?x=1", PageFormParser.resolve("", "/a/b?x=1"))
        assertEquals("/c", PageFormParser.resolve("/c", "/a/b"))
        assertEquals("/c", PageFormParser.resolve("https://www.kicktipp.de/c", "/a/b"))
        assertEquals("https://example.org/c", PageFormParser.resolve("https://example.org/c", "/a/b"))
        assertEquals("https://www.kicktipp.de.example.org/c", PageFormParser.resolve("https://www.kicktipp.de.example.org/c", "/a/b"))
        assertNull(PageFormParser.form(html, "other", "/a"))
    }

    @Test
    fun tellsWhereKicktippLedTo(): Unit = runTest {
        val sent = mutableListOf<String>()
        val http = KicktippHttp(
            HttpClient(
                MockEngine { request ->
                    if (request.method == HttpMethod.Post) {
                        sent += parseQueryString(request.body.toByteArray().decodeToString())["season"].orEmpty()
                        respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "/neu/"))
                    } else {
                        respond(request.url.encodedPathAndQuery)
                    }
                },
            ) { followRedirects = false },
        ) { "" }
        assertEquals(KicktippPage("/neu/", "/neu/"), http.send(form, form.filledIn(emptyMap())!!))
        assertEquals(listOf("7"), sent)
        assertEquals("/search?name=a+b", http.send(form.copy(action = "/search?old=1", isPost = false), listOf("name" to "a b")).path)
        assertFailsWith<KicktippException.UnexpectedPage> { http.send(form.copy(action = "//example.org"), emptyList()) }
    }

    /** Otherwise a test that ends in the middle of a request would block all others. */
    @Test
    fun onlyWaitsForRequestsOfTheSameSession(): Unit = runTest {
        val hanging = KicktippHttp(HttpClient(MockEngine { awaitCancellation() })) { "" }
        val other = KicktippHttp(HttpClient(MockEngine { respond("ok") })) { "" }
        val request = launch(start = CoroutineStart.UNDISPATCHED) { hanging.page("/a") }
        assertEquals("ok", other.page("/b"))
        request.cancelAndJoin()
    }
}
