package io.github.cmdjulian.tippkurve.groups

import io.github.cmdjulian.tippkurve.kicktipp.Community
import io.github.cmdjulian.tippkurve.kicktipp.KicktippPage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GroupsParserTest {
    @Test
    fun listsTheGroupsOfTheUser() {
        val html = content("""<a href="/cafe-runde/">Café Runde</a><a href="/info/profil/">Profil</a><a href="/info/">Info</a><a href="/leer/"></a>""")
        assertEquals(listOf(Community("cafe-runde", "Café Runde"), Community("leer", "leer")), GroupsParser.myGroups(html))
        assertEquals(emptyList(), GroupsParser.myGroups(content("Noch keine")))
        assertNull(GroupsParser.myGroups("<p>Wartung</p>"))
    }

    @Test
    fun readsTheCompetitionsBelowTheirHeadings() {
        val page = assertNotNull(GroupsParser.createPage(createHtml(), "/info/tippspiel/anlegen"))
        assertEquals("wettbewerbangebotForm.saisonId", page.competitionField)
        val first = Competition("11", "Erste Liga")
        val expected = listOf(CompetitionSection("TOP", listOf(first)), CompetitionSection("Pokal", listOf(first, Competition("22", "Pokal 26/27"))))
        assertEquals(expected, page.sections)
        assertEquals(listOf("name", "tippername"), page.form.fields.map { it.name })
        assertNull(GroupsParser.createPage(content("Wartung"), "/"))
    }

    @Test
    fun readsOpenGroupsAndWhereTheyContinue() {
        val open = GroupsParser.openGroups(openHtml("eins", "info", next = "2"), "/info/tippspiel/offen/")
        assertEquals(listOf(OpenGroup("eins", "Runde eins", "Kurz", "Lang und breit")), open.groups)
        assertEquals("/info/tippspiel/offen/2", open.next)
        assertNull(GroupsParser.openGroups(openHtml("eins"), "/info/tippspiel/offen/2").next)
        for (elsewhere in listOf("https://example.org/2", "//example.org/2", "https://www.kicktipp.de.example.org/2", "/andere/2")) {
            assertNull(GroupsParser.openGroups(openHtml("eins", next = elsewhere), "/info/tippspiel/offen/").next, elsewhere)
        }
        assertEquals(OpenGroups(emptyList(), null), GroupsParser.openGroups("", "/"))
    }

    @Test
    fun tellsErrorsFromHintsAndIgnoresHiddenOnes() {
        assertEquals(mapOf("name" to "Schon vergeben"), GroupsParser.messages(createHtml("Schon vergeben")).byField)
        val messages = GroupsParser.messages(
            content(
                """<div class="messagebox errors"><p class="error">Kaputt</p></div><div class="messagebox notice">Tipp</div>
                <div class="messagebox errors" style="display: none">Versteckt</div>
                <div class="formrow error"><label>Wettbewerb</label><input type="hidden" name="season"/><span class="fehler">Fehlt</span></div>""",
            ),
        )
        assertEquals(PageMessages(listOf("Kaputt"), mapOf("season" to "Fehlt"), listOf("Tipp")), messages)
        assertTrue(messages.hasErrors)
    }

    @Test
    fun readsWhateverAGroupAsks() {
        val page = assertNotNull(GroupsParser.joinPage(KicktippPage("/neu/mitgliedwerden?code=1", content(JOIN_FORM, "Neue Freunde"))))
        assertEquals("Neue Freunde", page.name)
        assertEquals("Willkommen!", page.text)
        assertEquals("/neu/mitgliedwerden", page.form?.action)
        assertEquals(listOf("tippername", "kennwort"), page.form?.fields?.map { it.name })
        assertNull(GroupsParser.joinPage(KicktippPage("/info/tippspiel/suchen", SEARCH_HTML)))
    }

    @Test
    fun neverShowsAFormForSomethingElse() {
        fun form(action: String) = """<form action="$action" method="post"><input name="x"/></form>"""
        val login = content(form("/neu/profil/loginaction") + form("/andere/mitgliedwerden") + form("https://example.org/"))
        assertNull(GroupsParser.joinPage(KicktippPage("/neu/mitgliedwerden", login))?.form)
        assertNull(GroupsParser.joinPage(KicktippPage("/neu/", content(form("/neu/tippabgabe"))))?.form)
        val long = GroupsParser.joinPage(KicktippPage("/neu/", content("<p>" + "Wort ".repeat(300) + "</p>")))
        assertTrue(long!!.text.length <= 602 && long.text.endsWith("Wort …"))
    }

    @Test
    fun followsSharedLinks() {
        assertEquals(GroupLink("neu"), GroupsParser.link("https://www.kicktipp.de/neu/"))
        assertEquals(GroupLink("neu"), GroupsParser.link("Mach mit: kicktipp.de/Neu/tippabgabe?bonus=true, ja?"))
        assertEquals(GroupLink("neu", "code=a1"), GroupsParser.link("http://www.kicktipp.com/neu/mitgliedwerden?code=a1"))
        for (text in listOf("Kommt zu kicktipp.de/neu!", "Hier: www.kicktipp.de/neu.", "Unsere Runde (kicktipp.de/neu)", "<https://www.kicktipp.de/neu>")) {
            assertEquals(GroupLink("neu"), GroupsParser.link(text), text)
        }
        assertEquals(GroupLink(""), GroupsParser.link("kicktipp.de/info/"))
        assertNull(GroupsParser.link("Meine Runde"))
        assertNull(GroupsParser.link("https://nichtkicktipp.de/neu/"))
    }
}
