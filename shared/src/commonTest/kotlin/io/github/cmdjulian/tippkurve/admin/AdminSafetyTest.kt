package io.github.cmdjulian.tippkurve.admin

import io.github.cmdjulian.tippkurve.kicktipp.FieldKind
import io.github.cmdjulian.tippkurve.kicktipp.FieldOption
import io.github.cmdjulian.tippkurve.kicktipp.FormButton
import io.github.cmdjulian.tippkurve.kicktipp.FormField
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AdminSafetyTest {
    private fun button(text: String, name: String = "ok") = FormButton(name, "", text)

    @Test
    fun knowsLinksThatDelete() {
        assertEquals(Risk.Destructive, AdminSafety.riskOfLink("Weiter", "tipprundeentfernen"))
        assertEquals(Risk.Destructive, AdminSafety.riskOfLink("Weiter", "karteileichenentfernen?tippsaisonId=1"))
        assertEquals(Risk.Destructive, AdminSafety.riskOfLink("Mitglied löschen", "mitglied?tipperId=1"))
        assertEquals(Risk.Destructive, AdminSafety.riskOfLink("Anna", "mitgliederliste?reset=true"))
    }

    @Test
    fun onlyTrustsPagesThatShowSomething() {
        assertEquals(Risk.None, AdminSafety.riskOfLink("Mitglieder", "mitgliederliste?tippsaisonId=1&sortierungNach=name"))
        assertEquals(Risk.None, AdminSafety.riskOfLink("Übersicht", ""))
        assertEquals(Risk.None, AdminSafety.riskOfLink("Neue Regel", "punkteregelanlegen"))
        assertEquals(Risk.Unknown, AdminSafety.riskOfLink("Annehmen", "antragannehmen?tipperId=1"))
        assertEquals(Risk.Unknown, AdminSafety.riskOfLink("Mitglieder", "mitgliederliste?los=true"))
    }

    @Test
    fun asksForWhatAButtonDoes() {
        assertEquals(Risk.Destructive, AdminSafety.riskOfButton(button("Löschen"), true, "", ""))
        assertEquals(Risk.Destructive, AdminSafety.riskOfButton(button("Ja"), true, "mitgliedentfernen", ""))
        assertEquals(Risk.Destructive, AdminSafety.riskOfButton(button("Ja", name = "delete"), true, "", ""))
        assertEquals(Risk.None, AdminSafety.riskOfButton(button("Abbrechen"), true, "mitgliedentfernen", ""))
        assertEquals(Risk.None, AdminSafety.riskOfButton(button("Speichern"), true, "spielregel", "spielregel"))
        assertEquals(Risk.Unknown, AdminSafety.riskOfButton(button("Name ändern"), true, "tipprundenameaendern", ""))
        assertEquals(Risk.Unknown, AdminSafety.riskOfButton(button("Einladen"), true, "einladunganlegen", ""))
        assertEquals(Risk.None, AdminSafety.riskOfButton(null, false, "mitgliederliste", ""))
        assertEquals(Risk.Destructive, AdminSafety.riskOfButton(button("Weiter"), true, "mitgliedentfernen", "mitgliedentfernen"))
        assertEquals(Risk.Unknown, AdminSafety.riskOfButton(button("OK"), false, "mitgliedsantragliste", "antragannehmen"))
        assertTrue(AdminSafety.isSaving(button("Änderungen speichern")))
        assertFalse(AdminSafety.isSaving(button("Änderungen verwerfen")))
    }

    @Test
    fun knowsChangesThatLoseSomething() {
        val chat = FormField("chat", FieldKind.Checkbox, "Chat", "", listOf("on"), listOf(FieldOption("on", "Chat")))
        assertEquals("Alle Nachrichten gehen verloren.", AdminSafety.lossBy(chat, "Alle Nachrichten gehen verloren.", emptyList()))
        assertNull(AdminSafety.lossBy(chat, "Alle Nachrichten gehen verloren.", listOf("on")))
        assertNull(AdminSafety.lossBy(chat, "Für alle Mitglieder.", emptyList()))
        val tips = FormField("tips", FieldKind.Radio, "Tipps", "", listOf("a"), listOf(FieldOption("a", "Behalten"), FieldOption("b", "Tipps löschen")))
        assertEquals("Tipps löschen", AdminSafety.lossBy(tips, "", listOf("b")))
        val text = FormField("text", FieldKind.Text, "Text", "", listOf("a"))
        assertNull(AdminSafety.lossBy(text, "", listOf("löschen")))
    }
}
