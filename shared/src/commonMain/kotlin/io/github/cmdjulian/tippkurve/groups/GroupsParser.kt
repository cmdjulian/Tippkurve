package io.github.cmdjulian.tippkurve.groups

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element
import io.github.cmdjulian.tippkurve.kicktipp.Community
import io.github.cmdjulian.tippkurve.kicktipp.FormField
import io.github.cmdjulian.tippkurve.kicktipp.KicktippPage
import io.github.cmdjulian.tippkurve.kicktipp.KicktippParser
import io.github.cmdjulian.tippkurve.kicktipp.PageForm
import io.github.cmdjulian.tippkurve.kicktipp.PageFormParser

/** Knows the markup of the pages on which groups are created, found and joined. */
internal object GroupsParser {
    const val JOIN_PAGE = "mitgliedwerden"
    private const val OPEN_GROUPS = "/info/tippspiel/offen/"
    private const val MAX_TEXT = 600
    private val linkPattern = Regex("""(?:^|[\s/.(<"])kicktipp\.[a-z.]{2,6}/([^/?#\s]*)(?:/([^?#\s]*))?(?:\?([^#\s]*))?""", RegexOption.IGNORE_CASE)
    private val slugPattern = Regex("""[a-z0-9][a-z0-9_-]*""")
    private val groupPath = Regex("""^/([^/?#]+)/?$""")
    private val reservedPaths = setOf("info", "service", "assets")

    /** The user's groups, whatever their names look like. Null if [html] is another page, which is not the same as no groups. */
    fun myGroups(html: String): List<Community>? = KicktippParser.withoutFormerGroups(html).selectFirst(".pagecontent")?.select("a[href]")?.mapNotNull { link ->
        val slug = groupPath.find(link.attr("href"))?.groupValues?.get(1)?.takeIf(::isSlug) ?: return@mapNotNull null
        Community(slug, link.text().trim().ifEmpty { slug })
    }?.distinctBy(Community::slug)

    fun createPage(html: String, path: String): CreatePage? {
        val element = Ksoup.parse(html).getElementById("tipprundeAnlegenForm") ?: return null
        val competitions = element.select("a[data-saisonid]")
        val sections = competitions.groupBy { it.closest(".dropdowncontent")?.let { list -> headingOf(it, list) }.orEmpty() }.map { (title, links) ->
            CompetitionSection(title, links.map { Competition(it.attr("data-saisonid"), it.attr("data-liganame").trim().ifEmpty { it.text().trim() }) })
        }
        return CreatePage(
            form = PageFormParser.parse(element, path),
            competitionField = competitions.firstOrNull()?.closest(".forminput")?.selectFirst("input[type=hidden]")?.attr("name"),
            sections = sections,
        )
    }

    /** The last heading in front of [link]. Kicktipp puts them next to the lists, not around them. */
    private fun headingOf(link: Element, list: Element): String {
        var title = ""
        for (element in list.select("h2, a[data-saisonid]")) {
            if (element === link) break
            if (element.tagName() == "h2") title = element.text().trim()
        }
        return title
    }

    fun openGroups(html: String, path: String): OpenGroups {
        val content = Ksoup.parse(html).selectFirst(".pagecontent") ?: return OpenGroups(emptyList(), null)
        val groups = content.select("a.iconbox[href]").mapNotNull { link ->
            val slug = groupPath.find(link.attr("href"))?.groupValues?.get(1)?.takeIf(::isSlug) ?: return@mapNotNull null
            fun text(part: String) = link.selectFirst(".iconbox-$part")?.text()?.trim().orEmpty()
            OpenGroup(slug, text("title").ifEmpty { slug }, text("subtitle"), text("article"))
        }
        val next = content.selectFirst("a.next.enabled[href]")?.attr("href")?.takeIf(String::isNotEmpty)
        return OpenGroups(groups.distinctBy(OpenGroup::slug), next?.let { PageFormParser.resolve(it, path) }?.takeIf { it.startsWith(OPEN_GROUPS) })
    }

    fun searchForm(html: String, path: String): PageForm? = PageFormParser.form(html, "tipprundeSuchenForm", path)

    /** Null if [page] does not belong to a group, for example because there is none at that address. */
    fun joinPage(page: KicktippPage): JoinPage? {
        val slug = slugOf(page.path) ?: return null
        val document = Ksoup.parse(page.html)
        val content = document.selectFirst(".pagecontent")
        val forms = content?.select("form").orEmpty().map { PageFormParser.parse(it, page.path) }
            // Never the one that asks for the password of the Kicktipp account.
            .filter { it.isPost && it.action.startsWith("/$slug/") && !it.action.startsWith("/$slug/profil/") }
        return JoinPage(
            slug = slug,
            name = document.selectFirst("#title .line1")?.text()?.trim()?.takeIf(String::isNotEmpty),
            text = content?.let(::explanation).orEmpty(),
            form = forms.find { JOIN_PAGE in it.action } ?: forms.firstOrNull().takeIf { JOIN_PAGE in page.path },
            messages = messages(document),
        )
    }

    private fun explanation(content: Element): String {
        val copy = content.clone()
        copy.select("form, script, style, table, .messagebox, .menu, .ktabs, .hidden").forEach(Element::remove)
        val text = copy.text().trim()
        return if (text.length <= MAX_TEXT) text else text.take(MAX_TEXT).substringBeforeLast(' ') + " …"
    }

    fun messages(html: String): PageMessages = messages(Ksoup.parse(html))

    private fun messages(document: Document): PageMessages {
        val boxes = document.select(".pagecontent .messagebox, .pagecontent [class*=error], .pagecontent [class*=fehler]")
            // Kicktipp prepares hidden boxes for its scripts, and may mark whole rows as wrong.
            .filter { box -> !box.isHidden && box.text().isNotBlank() && box.select("input, select, textarea, label").isEmpty() }
            .filterNot { box -> box.parents().any { it.hasClass("messagebox") } }
        val (errors, notices) = boxes.partition { it.isError }
        val byField = errors.mapNotNull { box -> fieldNextTo(box)?.let { it to box.text().trim() } }
        return PageMessages(
            errors = errors.filter { fieldNextTo(it) == null }.map { it.text().trim() }.distinct(),
            byField = byField.groupBy({ it.first }, { it.second }).mapValues { (_, texts) -> texts.distinct().joinToString(" ") },
            notices = notices.map { it.text().trim() }.distinct(),
        )
    }

    private val Element.isError: Boolean get() = className().lowercase().let { "error" in it || "fehler" in it }

    private val Element.isHidden: Boolean
        get() = (listOf(this) + parents()).any { it.hasClass("hidden") || "display:none" in it.attr("style").replace(" ", "") }

    private fun fieldNextTo(box: Element): String? {
        val row = box.closest(".formrow") ?: return null
        return (row.selectFirst("input[name]:not([type=hidden]), select[name], textarea[name]") ?: row.selectFirst("input[name]"))?.attr("name")
    }

    /** The group in a link that somebody shared, also in the middle of a text. Null if [text] is not a link to Kicktipp. */
    fun link(text: String): GroupLink? {
        val (slug, page, query) = linkPattern.find(text)?.destructured ?: return null
        // In a sentence, a link can be followed by a full stop or a bracket.
        return GroupLink(
            slug.lowercase().trimEnd { !it.isLetterOrDigit() }.takeIf(::isSlug).orEmpty(),
            query.takeIf { it.isNotEmpty() && page.trimEnd('/') == JOIN_PAGE },
        )
    }

    /** The group that the page at [path] belongs to. */
    fun slugOf(path: String): String? = path.removePrefix("/").substringBefore('?').substringBefore('/').takeIf(::isSlug)

    private fun isSlug(text: String) = slugPattern.matches(text) && text !in reservedPaths

    /** The fields of a new group, which the app explains in its own words. */
    val PageForm.nameField: FormField? get() = fields.find { it.name == "name" }
    val PageForm.playerField: FormField? get() = fields.find { it.name == "tippername" }
}
