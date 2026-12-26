package io.github.cmdjulian.tippkurve.admin

import io.github.cmdjulian.tippkurve.kicktipp.FormButton
import io.github.cmdjulian.tippkurve.kicktipp.KicktippHttp
import io.github.cmdjulian.tippkurve.kicktipp.KicktippPage
import io.github.cmdjulian.tippkurve.kicktipp.PageForm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Kicktipp led to a page outside of the admin area of the group, for example because the user is no longer the admin. */
internal class LeftAdminArea(path: String) : Exception("Kicktipp hat den Bereich für Spielleiter verlassen.") {
    /** The group then has another address. */
    val isOtherGroup = "/spielleiter/" in path

    /** Kicktipp keeps the data for two more weeks. */
    val isDeleted = path.substringBefore('?').endsWith("/loeschvormerkung")
}

/** Kicktipp no longer offers what the user has chosen. */
internal class FormChanged : Exception("Das Formular bei Kicktipp hat sich geändert. Lade die Seite neu.")

/** The form leads out of the admin area, so it was not sent. */
internal class FormElsewhere : Exception("Dieses Formular kannst du nur im Browser abschicken. Es wurde nichts gesendet.")

/** The only way to the pages below the admin area of [community], and to nothing else. */
internal class AdminRepository(private val community: String, private val http: KicktippHttp = KicktippHttp()) {
    private val parser = AdminParser(community)

    suspend fun open(path: String, isArchive: Boolean = false): AdminContent {
        if (adminPage(path, community) == null) throw LeftAdminArea(path)
        val content = read(http.open(path, community.takeIf { isArchive }))
        return if (content.isCutOff) content.withAllMembers(isArchive) else content
    }

    suspend fun send(form: PageForm, changes: Map<String, List<String>>, button: FormButton?, isArchive: Boolean = false): AdminContent {
        if (adminPage(form.action, community) == null) throw FormElsewhere()
        val fields = form.filledIn(changes, button) ?: throw FormChanged()
        return read(http.send(form, fields, community.takeIf { isArchive }))
    }

    private suspend fun read(page: KicktippPage): AdminContent {
        if (adminPage(page.path, community) == null) throw LeftAdminArea(page.path)
        return withContext(Dispatchers.Default) { parser.parse(page.html, page.path) }
    }

    private val AdminBlock.members: List<AdminLink>
        get() = (this as? AdminBlock.Links)?.links.orEmpty().filter { MEMBER in it.target && it.subject != null }

    /** Kicktipp's search for members only starts with some of them, and asks for the others while someone types. */
    private val AdminContent.isCutOff: Boolean
        get() = "/tippsnachtragen" in path && forms.any { form -> form.content.any { it.members.size >= SEARCH_LIMIT } }

    private suspend fun AdminContent.withAllMembers(isArchive: Boolean): AdminContent {
        val found = forms.flatMap(AdminBlock.Form::content).first { it.members.isNotEmpty() }.members
        val season = seasonOf(found.first().target)
        val list = read(http.open("/$community/spielleiter/mitgliederliste" + season?.let { "?$it" }.orEmpty(), community.takeIf { isArchive }))
        val ids = list.blocks.filterIsInstance<AdminBlock.Table>().flatMap(AdminBlock.Table::rows).mapNotNull(AdminRow::link)
            .filter { MEMBER in it.target }.associate { it.target.substringAfter(MEMBER).substringBefore('&') to it.text }
        if (ids.size <= found.size) return this
        val all = ids.map { (id, name) ->
            val target = found.first().target.substringBefore('?') + "?" + listOfNotNull(MEMBER + id, season).joinToString("&")
            found.first().copy(text = name, target = target, subject = name)
        }
        return copy(
            blocks = blocks.map { block ->
                if (block is AdminBlock.Form) block.copy(content = block.content.map { if (it.members.isEmpty()) it else AdminBlock.Links(all) }) else block
            },
        )
    }

    private fun seasonOf(target: String) = target.substringAfter('?', "").split('&').find { it.startsWith("tippsaisonId=") }

    private companion object {
        const val MEMBER = "tipperId="
        const val SEARCH_LIMIT = 20
    }
}
