package io.github.cmdjulian.tippkurve.admin

import io.github.cmdjulian.tippkurve.kicktipp.FieldKind
import io.github.cmdjulian.tippkurve.login.KICKTIPP_URL
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** All pages are shortened from Kicktipp's, with invented names. */
class AdminParserTest {
    private val parser = AdminParser("runde")
    private fun parse(content: String, page: String = "mitgliederliste", menu: String = "") = parser.parse(
        """<div id="navigation">$menu</div><div class="pagetitle">Titel</div><div class="pagecontent">$content</div>""",
        "/runde/spielleiter/$page",
    )

    @Test
    fun staysBelowTheAdminArea() {
        assertEquals("mitgliederliste?a=1", adminPage("/runde/spielleiter/mitgliederliste?a=1#x", "runde"))
        assertEquals("", adminPage("/runde/spielleiter", "runde"))
        assertNull(adminPage("/runde/spielleiterin", "runde"))
        assertNull(adminPage("/runde/tippabgabe", "runde"))
        assertNull(adminPage("/andere/spielleiter/chats", "runde"))
        assertNull(adminPage("/runde/spielleiter/../profil", "runde"))
        assertNull(adminPage("/runde/spielleiter/%2E%2e/profil", "runde"))
    }

    @Test
    fun opensOtherPagesOnlyInTheBrowser() {
        val path = "/runde/spielleiter/chats"
        assertEquals(AdminLink("Regeln", "/runde/spielleiter/spielregel"), parser.link("spielregel", "Regeln", path))
        assertEquals("/runde/spielleiter/spielregel", parser.link("$KICKTIPP_URL/runde/spielleiter/spielregel", "Regeln", path)?.target)
        assertEquals(AdminLink("Profil", "$KICKTIPP_URL/profil", isExternal = true), parser.link("/profil", "Profil", path))
        assertEquals(AdminLink("Datei", "$KICKTIPP_URL/runde/spielleiter/datenexport", isExternal = true), parser.link("datenexport", "Datei", path))
        assertEquals(AdminLink("Mehr", "https://example.org/", isExternal = true), parser.link("https://example.org/", "Mehr", path))
        assertEquals(AdminLink("Mehr", "$KICKTIPP_URL.example.org/", isExternal = true), parser.link("$KICKTIPP_URL.example.org/", "Mehr", path))
        assertEquals("Chats", parser.link("chats", "", path)?.text)
        assertEquals(true, parser.link("punkteregelanlegen", "Neu", path)?.isAdd)
        assertNull(parser.link("javascript:void(0)", "Mehr", path))
        assertNull(parser.link("mailto:a@example.org", "Mail", path))
        assertNull(parser.link("#oben", "Nach oben", path))
    }

    @Test
    fun readsTheMenu() {
        val menu = """<a href="/runde/">Start</a><a href="/runde/spielleiter/">Übersicht</a><a href="/runde/spielleiter/chats">Chats</a>
            <a href="/runde/spielleiter/chats">Chats</a><a href="/runde/mdesign">Design</a><a href="/info/hilfe">Hilfe</a>"""
        val page = parse("", menu = menu)
        assertEquals(listOf("Chats", "Design"), page.menu.map(AdminLink::text))
        assertEquals("Titel", page.title)
        assertEquals(emptyList(), page.blocks)
    }

    @Test
    fun readsMembers() {
        val table = parse(
            """<table class="ktable"><thead><tr><th>Nr.</th><th><a class="sort-aktiv" href="?sortierungNach=name">Name</a></th><th>E-Mail</th><th>Leer</th></tr></thead>
            <tbody><tr data-url="mitgliedanzeigen?tipperId=1"><td>1</td><td>Anna</td><td>anna@example.org</td><td></td></tr>
            <tr data-url="mitgliedanzeigen?tipperId=2"><td>2</td><td>Ben</td><td>ben@example.org</td><td></td></tr></tbody></table>""",
        ).blocks.single()
        assertIs<AdminBlock.Table>(table)
        assertEquals(listOf("Name", "E-Mail"), table.columns.map(AdminColumn::title))
        assertTrue(table.columns.first().isSorted)
        assertEquals(AdminLink("Anna", "/runde/spielleiter/mitgliedanzeigen?tipperId=1", subject = "Anna"), table.rows.first().link)
        assertEquals(listOf("Ben", "ben@example.org"), table.rows.last().cells.map(AdminCell::text))
    }

    @Test
    fun readsTheCalendar() {
        val row = """<td>1.1.2027</td><td>1.1.2027</td><td>FC Rot</td><td>FC Blau</td>"""
        val table = parse(
            """<table><thead><tr><th>Termin</th><th>Tipptermin</th><th colspan="2">Spielpaarung/Frage</th></tr></thead>
            <tbody><tr><td colspan="4">1. Spieltag</td></tr><tr>$row<td><a href="tippspielaendern?spielId=1">ändern</a></td></tr></tbody></table>""",
        ).blocks.single()
        assertIs<AdminBlock.Table>(table)
        assertEquals(listOf("Termin", "Spielpaarung/Frage"), table.columns.map(AdminColumn::title).take(2))
        assertEquals("1. Spieltag", table.rows.first().takeIf(AdminRow::isHeading)?.cells?.first()?.text)
        assertEquals("FC Rot – FC Blau", table.rows.last().cells[1].text)
        assertEquals("FC Rot – FC Blau", table.rows.last().link?.subject)
    }

    @Test
    fun readsTablesInTables() {
        val table = parse(
            """<table><thead><tr><th>Name</th><th>Punkte</th></tr></thead><tbody><tr><td>2 - 4 Punkte</td><td><table><tbody>
            <tr><th></th><th>Tendenz</th></tr><tr><th>Sieg</th><td>2</td></tr></tbody></table></td></tr></tbody></table>""",
        ).blocks.single()
        assertIs<AdminBlock.Table>(table)
        assertEquals(listOf("Sieg", "2"), table.rows.single().cells[1].table?.rows?.single()?.cells?.map(AdminCell::text))
    }

    @Test
    fun tellsThatATableIsEmpty() {
        val none = parse("""<table><thead><tr><th>A</th><th>B</th></tr></thead><tbody><tr><td colspan="2">Keine Einträge</td></tr></tbody></table>""")
        assertEquals(listOf<AdminBlock>(AdminBlock.Paragraph("Keine Einträge")), none.blocks)
        assertEquals(emptyList(), parse("<table><tbody></tbody></table>").blocks)
    }

    @Test
    fun readsNavigationInThePage() {
        val blocks = parse(
            """<div class="ktabs"><div class="tab active-true"><a href="?a=1">Eins</a></div><div class="tab"><a href="?a=2">Zwei</a></div></div>
            <div class="spieltagsauswahl"><div class="prevnextPrev"><a href="?spieltagIndex=1"></a></div><div class="prevnextTitle">2. Spieltag</div>
            <div class="prevnextNext"><a href="?spieltagIndex=3"></a></div></div>
            <div class="dropdownselect"><span class="label">Saison</span><div class="dropdowncontent"><a href="?saisonId=1">Alt</a></div></div>
            <div class="menu"><a href="chats">Chats</a></div><div class="button"><a href="tipprundeentfernen">Löschen</a></div>
            <h2>Mehr</h2><p>Ein <b>Text</b>.<br/>Neue Zeile</p><div class="hidden">Nichts</div><script>x</script>""",
        ).blocks
        assertEquals(0, assertIs<AdminBlock.Tabs>(blocks[0]).selected)
        val stepper = assertIs<AdminBlock.Stepper>(blocks[1])
        assertEquals("2. Spieltag" to "/runde/spielleiter/mitgliederliste?spieltagIndex=3", stepper.title to stepper.next?.target)
        assertEquals("Alt", assertIs<AdminBlock.Stepper>(blocks[2]).all.single().text)
        assertEquals(listOf(Risk.None, Risk.Destructive), assertIs<AdminBlock.Links>(blocks[3]).links.map(AdminLink::risk))
        assertEquals(AdminBlock.Heading("Mehr"), blocks[4])
        assertEquals(AdminBlock.Paragraph("Ein Text.\nNeue Zeile"), blocks[5])
        assertEquals(6, blocks.size)
    }

    @Test
    fun readsNotices() {
        val page = parse(
            """<div class="messagebox notice"><p><b>Hinweis</b></p><p>Eins</p><p>Zwei</p></div><div class="messagebox errors">Name fehlt</div>
            <div class="messagebox success">Gespeichert</div><div class="messagebox errors hidden">Nie</div><div class="messagebox"></div>
            <div class="form-error">Falsch</div>""",
        )
        assertEquals(
            listOf(
                AdminBlock.Notice("Hinweis", "Eins\nZwei", NoticeKind.Info),
                AdminBlock.Notice("", "Name fehlt", NoticeKind.Error),
                AdminBlock.Notice("", "Gespeichert", NoticeKind.Success),
                AdminBlock.Notice("", "Falsch", NoticeKind.Error),
            ),
            page.notices,
        )
        assertTrue(page.hasErrors)
    }

    @Test
    fun readsSettings() {
        val page = parse(
            """<form id="settings" action="anmeldung" method="post"><input type="hidden" name="_friends" value="on"/>
            <input type="hidden" name="old" value="1" disabled="disabled"/>
            <div class="formrow"><div class="formlabel"><label for="join1">Anmeldung</label></div><div class="formfield">
            <div class="forminput"><p><input id="join1" name="join" type="radio" value="all" checked="checked"/><label for="join1">Jedermann</label></p></div>
            <div class="forminput"><p><input id="join2" name="join" type="radio" value="password"/><label for="join2">Kennwort</label></p>
            <p><input name="password" type="text" disabled="disabled"/></p></div></div></div>
            <div class="formrow"><div class="formlabel">Freunde</div><div class="formfield"><div class="forminput">
            <input id="friends" name="friends" type="checkbox" value="true"/><label for="friends">Ja, Mitglieder dürfen einladen</label></div>
            <div class="formhelp">Hilfe</div></div></div>
            <div class="formrow"><div class="formlabel">Beginn</div><div class="formfield"><div class="forminput">
            <input name="start" data-ui="datetime" value=""/></div><div class="messagebox errors">Bitte ausfüllen</div></div></div>
            <div class="formrow"><div class="formlabel">Status</div><div class="formfield">Aktiv</div></div>
            <div class="formrow"><div class="formlabel">Abschnitt</div></div>
            <div class="formrow"><div class="formlabel"></div><div class="formfield"><button type="submit" name="save">Speichern</button></div></div>
            <select name="teams" multiple="multiple"><option value="1" selected="selected">Rot</option><option value="2">Blau</option></select>
            <input type="file" name="image"/></form>""",
        )
        val form = page.forms.single()
        val fields = form.content.filterIsInstance<AdminBlock.Field>()
        assertEquals("settings", form.key)
        assertEquals(form, page.form("settings"))
        assertEquals(listOf("_friends" to "on"), form.form.hidden)
        assertEquals(listOf("Anmeldung", "Freunde", "Beginn"), fields.take(3).map(AdminBlock.Field::label))
        assertEquals(listOf("Jedermann", "Kennwort"), form.field("join")?.options?.map { it.text })
        assertEquals("password", form.followUps.single().second.let { it.dependsOn.takeIf { _ -> it.name == "password" } })
        assertEquals("Mitglieder dürfen einladen" to "Hilfe", fields[1].note to fields[1].help)
        assertEquals("Format: TT.MM.JJJJ HH:MM", fields[2].help)
        assertEquals(mapOf("start" to "Bitte ausfüllen"), form.errors)
        assertTrue(AdminBlock.Info("Status", "Aktiv") in form.content)
        assertTrue(AdminBlock.Heading("Abschnitt") in form.content)
        assertEquals(FieldKind.Checkbox to listOf("1"), form.field("teams")?.let { it.kind to it.values })
        assertTrue(form.hasUpload)
        assertTrue(page.hasErrors)
    }

    @Test
    fun readsFieldsInTables() {
        val page = parse(
            """<form method="post"><table><thead><tr><th></th><th>Mitglied</th></tr></thead><tbody>
            <tr><td><input type="checkbox" name="ids" value="1"/></td><td>Anna</td></tr>
            <tr><td><input type="checkbox" name="ids" value="2"/></td><td>Ben</td></tr></tbody></table><button>Entfernen</button></form>""",
        )
        val form = page.forms.single()
        val table = assertNotNull(form.content.filterIsInstance<AdminBlock.Table>().singleOrNull())
        assertEquals(listOf(FieldRef("ids", "1")), table.rows.first().cells.first().fields)
        assertEquals(listOf("Anna", "Ben"), form.field("ids")?.options?.map { it.text })
        assertFalse(form.isSaving)
    }

    @Test
    fun formsForTheLayoutAreNoForms() {
        assertEquals(listOf<AdminBlock>(AdminBlock.Paragraph("Text")), parse("<form><p>Text</p></form>").blocks)
    }

    @Test
    fun readsFoundMembers() {
        val links = parse("""<div class="searchbox"><div class="resultrow"><a href="tippsnachtragen?tipperId=1">Anna</a></div></div>""").blocks.single()
        assertEquals("Anna", assertIs<AdminBlock.Links>(links).links.single().subject)
    }

    @Test
    fun sortsTheOverview() {
        val menu = listOf("chats", "neuigkeiten", "mitgliederliste").map { AdminLink(it, "/runde/spielleiter/$it") } +
            AdminLink("Design", "$KICKTIPP_URL/runde/mdesign", isExternal = true)
        val entries = entryPoints(menu, "runde")
        assertEquals(listOf("mitgliederliste", "chats", "neuigkeiten", "Design"), entries.map { it.link.text })
        assertEquals(listOf(AdminTopic.Members, AdminTopic.Settings, AdminTopic.Settings, AdminTopic.Website), entries.map(AdminEntryPoint::topic))
    }

    @Test
    fun readsWhereAFormLeads() {
        fun action(address: String) = parse("""<form action="$address" method="post"><input name="a"/></form>""").forms.single().form.action
        assertEquals("/runde/spielleiter/chats", action("$KICKTIPP_URL/runde/spielleiter/chats"))
        assertEquals("/runde/spielleiter/chats", action("chats"))
        assertNull(adminPage(action("https://example.org/runde/spielleiter/chats"), "runde"))
    }
}
