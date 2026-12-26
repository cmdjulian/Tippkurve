package io.github.cmdjulian.tippkurve.admin

import io.github.cmdjulian.tippkurve.ui.AppIcon

/** How the overview sorts the pages of the admin area. */
internal enum class AdminTopic(val title: String) {
    Members("Mitglieder"),
    Rules("Regeln"),
    Fixtures("Spielplan"),
    Settings("Einstellungen"),
    Website("Auf kicktipp.de"),
}

internal data class AdminEntryPoint(val link: AdminLink, val topic: AdminTopic, val icon: AppIcon, val note: String)

private class Known(val page: String, val topic: AdminTopic, val icon: AppIcon, val note: String)

/** In the order of the overview. */
private val knownPages = listOf(
    Known("mitgliederliste", AdminTopic.Members, AppIcon.Group, "Alle Mitglieder, anlegen und verwalten"),
    Known("anmeldunggrundeinstellungen", AdminTopic.Members, AppIcon.Person, "Wer beitreten darf, Einladungen und Anträge"),
    Known("teamsgrundeinstellungen", AdminTopic.Members, AppIcon.Star, "Mitglieder treten gemeinsam an"),
    Known("gruppierungen", AdminTopic.Members, AppIcon.Ranking, "Eigene Wertung, etwa nach Lieblingsverein"),
    Known("tippsnachtragen", AdminTopic.Members, AppIcon.Tips, "Tipps für ein Mitglied eintragen"),
    Known("punkteregelliste", AdminTopic.Rules, AppIcon.Star, "Punkte für Tendenz, Tordifferenz und Ergebnis"),
    Known("spielregel", AdminTopic.Rules, AppIcon.Rules, "Totomodus, Strategieverbot, Quoten, Sichtbarkeit"),
    Known("tippabgaberegelliste", AdminTopic.Rules, AppIcon.Bell, "Bis wann getippt werden darf"),
    Known("spielabschnitteaendern", AdminTopic.Rules, AppIcon.Refresh, "Verlängerung und Elfmeterschießen"),
    Known("tippspieltagliste", AdminTopic.Fixtures, AppIcon.Calendar, "Spieltage anlegen und benennen"),
    Known("tippkalenderliste", AdminTopic.Fixtures, AppIcon.Fixtures, "Spiele, Rennen und Bonusfragen"),
    Known("tippsaisonliste", AdminTopic.Fixtures, AppIcon.Play, "Neue Saison beginnen, alte ansehen"),
    Known("grundeinstellungen", AdminTopic.Settings, AppIcon.Settings, "Name, Schlagzeile und Sichtbarkeit"),
    Known("chats", AdminTopic.Settings, AppIcon.Chat, "Welche Chats es in der Runde gibt"),
    Known("sprachen", AdminTopic.Settings, AppIcon.Language, "In welchen Sprachen gespielt wird"),
    Known("rechtliches", AdminTopic.Settings, AppIcon.Shield, "Impressum und Datenschutz"),
)

/** Everything that Kicktipp really offers, also pages that this app does not know. */
internal fun entryPoints(menu: List<AdminLink>, community: String): List<AdminEntryPoint> = menu.map { link ->
    val page = if (link.isExternal) null else adminPage(link.target, community)?.substringBefore('?')
    val known = knownPages.find { it.page == page }
    val icon = known?.icon ?: if (link.isExternal) AppIcon.Browser else AppIcon.Open
    AdminEntryPoint(link, known?.topic ?: if (link.isExternal) AdminTopic.Website else AdminTopic.Settings, icon, known?.note.orEmpty())
}.sortedBy { entry -> knownPages.indexOfFirst { it.page == adminPage(entry.link.target, community) }.let { if (it < 0) knownPages.size else it } }
