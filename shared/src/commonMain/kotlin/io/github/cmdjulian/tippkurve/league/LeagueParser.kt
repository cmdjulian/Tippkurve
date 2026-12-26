package io.github.cmdjulian.tippkurve.league

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.nodes.Node
import com.fleeksoft.ksoup.nodes.TextNode
import io.github.cmdjulian.tippkurve.kicktipp.KicktippException
import io.github.cmdjulian.tippkurve.kicktipp.KicktippParser
import io.github.cmdjulian.tippkurve.kicktipp.MatchResult
import io.github.cmdjulian.tippkurve.kicktipp.PageFormParser
import io.github.cmdjulian.tippkurve.kicktipp.TipRule

/** Reads Kicktipp's pages about fixtures, league tables and rules. */
internal object LeagueParser {
    private val fixtureColumns = listOf("termin", "tipptermin", "heim", "gast", "ergebnis", "punkteregel")
    private val scorePattern = Regex("""[\d-]+\s*:\s*[\d-]+""")
    private val seasonParameter = Regex("""[?&]tippsaisonId=(\d+)""")

    // Not "tippsaisonId", which is about the group.
    private val competitionParameter = Regex("""[?&]saisonId=(\d+)""")
    private val headings = setOf("h1", "h2", "h3", "h4", "h5", "h6")
    private val blocks = setOf("p", "div", "ul", "ol", "dl", "dt", "dd", "section", "article", "br")
    private val ignored = setOf("script", "style", "form", "nav", "svg", "link")

    /** Null if the page shows the bonus questions, which Kicktipp has in the same place. */
    fun fixtures(html: String): FixtureDay? {
        val document = Ksoup.parse(html)
        val table = document.selectFirst("table#spiele") ?: return null
        val header = table.select("thead th")
        val names = header.map { it.attr("name") }.takeIf { "heim" in it && "gast" in it } ?: fixtureColumns
        var kickoff = ""
        val fixtures = table.select("tbody > tr").mapNotNull { row ->
            val cells = row.children().filter { it.tagName() == "td" }

            fun cell(name: String): Element? = cells.getOrNull(names.indexOf(name))
            val home = cell("heim") ?: return@mapNotNull null
            val away = cell("gast") ?: return@mapNotNull null
            val result = cell("ergebnis")
            // Other pages print the same kick-off only once.
            kickoff = cell("termin")?.text()?.trim().orEmpty().ifEmpty { kickoff }
            Fixture(
                match = MatchResult(
                    kickoff = kickoff,
                    home = longText(home),
                    away = longText(away),
                    score = result?.let(KicktippParser::score),
                    finished = result?.selectFirst(".kicktipp-abpfiff") != null,
                ),
                deadline = cell("tipptermin")?.text()?.trim()?.takeIf { it.isNotEmpty() && it != kickoff },
                resultNote = result?.text().orEmpty().replaceFirst(scorePattern, "").trim().takeIf { it.any(Char::isLetterOrDigit) }.orEmpty(),
                rule = cell("punkteregel")?.text()?.trim().orEmpty(),
                stage = names.withIndex().filter { it.value !in fixtureColumns }.mapNotNull { (index, _) ->
                    val value = cells.getOrNull(index)?.let(::longText)?.ifEmpty { null } ?: return@mapNotNull null
                    // A single letter says nothing without its heading.
                    if (value.length > 2) value else "${header.getOrNull(index)?.text().orEmpty()} $value".trim()
                }.joinToString(" · "),
            )
        }
        return FixtureDay(
            overview = KicktippParser.overview(html).copy(matches = fixtures.map(Fixture::match)),
            fixtures = fixtures,
            seasonId = document.selectFirst(".prevnext a[href*=spieltagIndex], .dropdowncontent a[href*=spieltagIndex]")
                ?.let { seasonParameter.find(it.attr("href")) }?.groupValues?.get(1),
        )
    }

    /** [path] is where the page came from. The list of tables is empty for a competition without any. */
    fun tables(html: String, path: String): LeagueTables {
        val content = Ksoup.parse(html).selectFirst("#kicktipp-content") ?: throw KicktippException.UnexpectedPage()
        val (options, competitions) = content.select("a[href]").filter { competitionParameter.containsMatchIn(it.attr("href")) }
            .partition { link -> link.parents().any { it.hasClass("optionoverlay") } }
        val tables = content.select("table:has(td.mannschaft)")
        return LeagueTables(
            competitions = competitions.map { tableLink(it, path) }.filter { it.label.isNotEmpty() }
                .distinctBy { competitionParameter.find(it.path)?.value?.drop(1) },
            options = options.map { tableLink(it, path) }.filter { it.label.isNotEmpty() },
            tables = tables.map { table(it, isOnly = tables.size == 1) },
        )
    }

    private fun tableLink(link: Element, path: String) =
        TableLink(link.text().trim(), sorted(PageFormParser.resolve(link.attr("href"), path)), link.parent()?.hasClass("active-true") == true)

    /** Kicktipp changes the order of the parameters from page to page, although the links are the same. */
    private fun sorted(path: String): String {
        val query = path.substringAfter('?', "")
        return if (query.isEmpty()) path else path.substringBefore('?') + "?" + query.split('&').sorted().joinToString("&")
    }

    private fun table(table: Element, isOnly: Boolean): TeamTable {
        val header = table.select("thead th").flatMap { cell -> List(cell.attr("colspan").toIntOrNull() ?: 1) { cell.text().trim() } }
        val columns = TableColumn.entries.associateWith { header.indexOf(it.title) }.filterValues { it >= 0 }
        var position = ""
        val rows = table.select("tr:has(td.mannschaft)").mapNotNull { row ->
            val cells = row.children().filter { it.tagName() == "td" }
            val team = cells.find { it.hasClass("mannschaft") } ?: return@mapNotNull null
            // Teams that share a place may leave the cell empty.
            position = cells.first().takeIf { it !== team }?.text()?.trim().orEmpty().ifEmpty { position }
            TeamRow(position, longText(team), columns.mapValues { (_, index) -> cells.getOrNull(index)?.text()?.trim().orEmpty() })
        }
        return TeamTable(if (isOnly) "" else tableTitle(table), columns.keys.toList(), rows)
    }

    /** Either in the head of the table itself or right above it. */
    private fun tableTitle(table: Element): String {
        table.selectFirst("caption, th.mannschaft")?.text()?.trim()?.ifEmpty { null }?.let { return it }
        var element: Element? = table
        while (element != null && element.id() != "kicktipp-content") {
            val above = element.previousElementSibling()
            if (above != null) return if (above.tagName() == "table" || above.selectFirst("table, a, form") != null) "" else above.text().trim()
            element = element.parent()
        }
        return ""
    }

    /** Everything that the page at [path] says, by its headings. */
    fun rules(html: String, path: String): List<RuleSection> {
        val document = Ksoup.parse(html)
        val content = document.selectFirst("#kicktipp-content .pagecontent") ?: throw KicktippException.UnexpectedPage()
        return RuleReader(path).read(content)
    }

    private class RuleReader(private val path: String) {
        private val sections = mutableListOf(RuleSection("", emptyList()))
        private val line = mutableListOf<RulePart>()

        fun read(content: Element): List<RuleSection> {
            content.childNodes().forEach { visit(it, isBold = false) }
            endLine()
            return sections.filter { it.blocks.isNotEmpty() || it.explanationPath != null }
        }

        private fun change(change: (RuleSection) -> RuleSection) {
            sections[sections.lastIndex] = change(sections.last())
        }

        private fun endLine(isListItem: Boolean = false) {
            val parts = line.dropWhile { it.text.isBlank() }.dropLastWhile { it.text.isBlank() }.toMutableList()
            line.clear()
            if (parts.isEmpty()) return
            parts[0] = parts[0].let { it.copy(text = it.text.trimStart()) }
            parts[parts.lastIndex] = parts.last().let { it.copy(text = it.text.trimEnd()) }
            change { it.copy(blocks = it.blocks + RuleBlock.Paragraph(parts, isListItem)) }
        }

        private fun visit(node: Node, isBold: Boolean) {
            if (node is TextNode) line += RulePart(node.text(), isBold)
            if (node !is Element || node.tagName() in ignored || node.hasClass("noprint")) return
            val tag = node.tagName()
            when {
                tag in headings -> {
                    endLine()
                    sections += RuleSection(node.text().trim(), emptyList())
                }

                tag == "table" -> {
                    endLine()
                    change { it.copy(blocks = it.blocks + table(node), tipRule = it.tipRule ?: tipRule(node)) }
                }

                tag == "a" && "punkteregelerklaerung" in node.attr("href") -> {
                    endLine()
                    change { it.copy(explanationPath = PageFormParser.resolve(node.attr("href"), path)) }
                }

                tag == "li" || tag in blocks -> {
                    endLine()
                    node.childNodes().forEach { visit(it, isBold) }
                    endLine(isListItem = tag == "li")
                }

                else -> node.childNodes().forEach { visit(it, isBold || tag == "b" || tag == "strong") }
            }
        }

        private fun table(table: Element): RuleBlock.Table {
            val rows = table.select("tr").map { row -> row.children().filter { it.tagName() == "td" || it.tagName() == "th" } }.filter { it.isNotEmpty() }
            val hasHeader = rows.firstOrNull()?.all { it.tagName() == "th" } == true
            // A cell across several columns leaves the others empty.
            val texts = rows.map { row -> row.flatMap { cell -> listOf(cell.text().trim()) + List((cell.attr("colspan").toIntOrNull() ?: 1) - 1) { "" } } }
            return if (hasHeader) RuleBlock.Table(texts.first(), texts.drop(1)) else RuleBlock.Table(emptyList(), texts)
        }

        /** Whether the rule uses quotas shows in what is right before the table. */
        private fun tipRule(table: Element): TipRule? =
            KicktippParser.tipRules(table.previousElementSibling()?.outerHtml().orEmpty() + table.outerHtml()).lastOrNull()
    }

    /** Kicktipp may print a long and a short form of a name side by side. */
    private fun longText(cell: Element): String = (cell.selectFirst(".visible-medium-block") ?: cell).text().trim()
}
