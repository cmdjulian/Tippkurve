package io.github.cmdjulian.tippkurve.admin

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.nodes.TextNode
import io.github.cmdjulian.tippkurve.kicktipp.FieldKind
import io.github.cmdjulian.tippkurve.kicktipp.PageForm
import io.github.cmdjulian.tippkurve.kicktipp.PageFormParser
import io.github.cmdjulian.tippkurve.login.KICKTIPP_URL

private const val STRUCTURE =
    "table, form, .menu, .messagebox, .button, input, select, textarea, button, .ktabs, .formrow, h1, h2, h3, h4, .searchbox, .dropdownselect, .spieltagsauswahl"
private val ignoredTags = setOf("script", "style", "noscript", "template", "button", "img", "svg", "iframe")
private val inlineTags = setOf("a", "b", "i", "u", "em", "strong", "span", "small", "br", "label", "sup", "font", "code")
private val headingTags = setOf("h1", "h2", "h3", "h4")
private val fieldTags = setOf("input", "select", "textarea")
private val errorClass = Regex("(^|\\s|-)(form)?(error|errors|fehler)", RegexOption.IGNORE_CASE)
private val successClass = Regex("success|erfolg", RegexOption.IGNORE_CASE)
private val warningClass = Regex("error|fehler|danger|alert", RegexOption.IGNORE_CASE)
private val titleColumns = Regex("name|mitglied|spielpaarung.*|frage|regel|team|gruppe", RegexOption.IGNORE_CASE)
private val downloads = Regex("herunterladen|download|datenexport|qr.?code|\\.(pdf|csv|xlsx?|png)", RegexOption.IGNORE_CASE)
private val numbered = Regex("\\[(\\d+)]$")
private val whitespace = Regex("\\s+")

/** The part of the address after the one of the admin area, or null if [path] is not below it. */
internal fun adminPage(path: String, community: String): String? {
    val page = path.substringBefore('#').removePrefix("/$community/spielleiter").takeIf { it != path.substringBefore('#') } ?: return null
    return page.removePrefix("/").takeIf {
        (page.isEmpty() || page[0] in "/?") && ".." !in page && "%2e" !in page.lowercase() && "//" !in page.substringBefore('?')
    }
}

/** Reads any page of the admin area of [community], also those that this app does not know. */
internal class AdminParser(private val community: String) {
    fun parse(html: String, path: String): AdminContent {
        val document = Ksoup.parse(html)
        val content = document.selectFirst(".pagecontent")
        return AdminContent(
            path = path,
            title = document.selectFirst(".pagetitle")?.text()?.trim().orEmpty(),
            blocks = content?.let { Reader(path).walk(it) }.orEmpty().merged(),
            menu = document.select("#navigation a[href]").mapNotNull { link(it, path) }.filter {
                if (it.isExternal) {
                    it.target.startsWith("$KICKTIPP_URL/$community/") && it.target != "$KICKTIPP_URL/$community/"
                } else {
                    adminPage(
                        it.target,
                        community,
                    ) !=
                        ""
                }
            }.distinctBy(AdminLink::target),
        )
    }

    fun link(element: Element, path: String, subject: String? = null): AdminLink? {
        val icon = element.selectFirst("[class*=icon]")
        val text = element.text().trim().ifEmpty { element.attr("title") }.ifEmpty { icon?.attr("title").orEmpty() }
        return link(element.attr("href"), text, path, subject)
    }

    /** Null for what is not a link to another page. */
    fun link(address: String, text: String, path: String, subject: String? = null): AdminLink? {
        if (address.isBlank() || address.startsWith("#") || (':' in address.substringBefore('/') && !address.startsWith("https://"))) return null
        val local = local(address)
        if (local.startsWith("https://")) return AdminLink(text, local, isExternal = true)
        if (local.startsWith("//")) return AdminLink(text, "https:$local", isExternal = true)
        val target = PageFormParser.resolve(local, path).substringBefore('#')
        val page = adminPage(target, community)
        if (page == null || downloads.containsMatchIn(page) || downloads.containsMatchIn(text)) {
            return AdminLink(text, KICKTIPP_URL + target, isExternal = true)
        }
        return AdminLink(
            text = text.ifEmpty { page.substringBefore('?').replaceFirstChar(Char::uppercase) },
            target = target,
            risk = AdminSafety.riskOfLink(text, page),
            isAdd = "anlegen" in page || "hinzufuegen" in page,
            isArchive = "archiviert" in text.lowercase(),
            subject = subject,
        )
    }

    private fun local(address: String): String =
        address.trim().let { if ("$it/".startsWith("$KICKTIPP_URL/")) it.removePrefix(KICKTIPP_URL).ifEmpty { "/" } else it }

    /** Several lists of links in a row look like one. */
    private fun List<AdminBlock>.merged(): List<AdminBlock> = fold(emptyList()) { blocks, next ->
        val last = blocks.lastOrNull()
        if (last is AdminBlock.Links && next is AdminBlock.Links) blocks.dropLast(1) + AdminBlock.Links((last.links + next.links).distinct()) else blocks + next
    }

    /** Goes through a page, or through one [form] on it. */
    private inner class Reader(private val path: String, private val form: Element? = null, private val fields: PageForm? = null) {
        /** The options of a radio button are one field, even if they are far apart. */
        private val seen = mutableSetOf<String>()
        private val forms = mutableListOf<String>()
        val errors = mutableMapOf<String, String>()

        fun walk(parent: Element): List<AdminBlock> {
            val blocks = mutableListOf<AdminBlock>()
            val text = StringBuilder()
            val links = mutableListOf<AdminLink>()

            fun flush() {
                val paragraph = text.toString().tidy()
                if (paragraph.any(Char::isLetterOrDigit) && links.none { it.text == paragraph }) blocks += AdminBlock.Paragraph(paragraph)
                if (links.isNotEmpty()) blocks += AdminBlock.Links(links.toList())
                text.clear()
                links.clear()
            }
            parent.childNodes().forEach { node ->
                when {
                    node is TextNode -> text.append(node.text())

                    node !is Element || node.tagName() in ignoredTags || isUseless(node) -> Unit

                    node.tagName() in inlineTags && node.select(STRUCTURE).isEmpty() && !node.hasClass("button") -> {
                        if (!isLabelOfField(node)) text.append(if (node.tagName() == "br") "\n" else " ${node.text()} ")
                        (listOf(node) + node.select("a[href]")).filter { it.tagName() == "a" }.distinct().forEach { a -> link(a, path)?.let(links::add) }
                    }

                    else -> {
                        flush()
                        blocks += block(node)
                    }
                }
            }
            flush()
            return blocks
        }

        /** Hidden texts are for the scripts of the website, unlike hidden fields, which another choice brings up. */
        private fun isUseless(element: Element) =
            (element.hasClass("hidden") || "display:none" in element.attr("style").replace(" ", "")) && element.select("input, select, textarea").isEmpty()

        private fun isLabelOfField(element: Element) = element.tagName() == "label" && fields != null && element.attr("for").isNotEmpty()

        private fun block(element: Element): List<AdminBlock> = when {
            element.tagName() == "form" -> readForm(element)
            element.tagName() == "table" -> listOfNotNull(readTable(element))
            element.tagName() in headingTags -> listOf(AdminBlock.Heading(element.text().trim())).filter { it.text.isNotEmpty() }
            element.tagName() in fieldTags -> listOfNotNull(readField(element))
            element.hasClass("messagebox") -> readNotice(element)
            element.hasClass("ktabs") -> listOfNotNull(readTabs(element))
            element.hasClass("spieltagsauswahl") -> listOfNotNull(readStepper(element))
            element.hasClass("dropdownselect") -> listOfNotNull(readPicker(element))
            element.hasClass("searchbox") -> readLinks(element.select(".resultrow a[href]"))
            element.hasClass("menu") || element.hasClass("button") -> readLinks(element.select("a[href]"))
            element.hasClass("formrow") -> readFormRow(element)
            element.select(STRUCTURE).isEmpty() -> readText(element)
            else -> walk(element)
        }

        private fun readLinks(elements: List<Element>) =
            listOf(AdminBlock.Links(elements.mapNotNull { link(it, path, it.text().trim().takeIf { _ -> it.closest(".resultrow") != null }) }))
                .filter { it.links.isNotEmpty() }

        private fun readText(element: Element): List<AdminBlock> {
            if (errorClass.containsMatchIn(element.className())) {
                return listOfNotNull(
                    element.text().trim().takeIf(String::isNotEmpty)?.let { AdminBlock.Notice("", it, NoticeKind.Error) },
                )
            }
            val items = element.children().filter { it.tagName() in setOf("p", "li", "div", "ul", "ol") }
            return if (items.isEmpty()) {
                listOfNotNull(element.tidyText().takeIf(String::isNotEmpty)?.let(AdminBlock::Paragraph)) +
                    readLinks(element.select("a[href]").filter { !it.attr("href").startsWith("#") })
            } else {
                walk(element)
            }
        }

        private fun readNotice(element: Element): List<AdminBlock> {
            val paragraphs = element.children().filter { it.tagName() in setOf("p", "ul", "div", "li") }.map { it.tidyText() }.filter(String::isNotEmpty)
            val title = element.selectFirst("p")?.takeIf { p ->
                paragraphs.size > 1 && p.children().singleOrNull()?.let { it.tagName() == "b" && it.text() == p.text() } == true
            }
            val text = if (paragraphs.isEmpty()) element.tidyText() else paragraphs.drop(if (title == null) 0 else 1).joinToString("\n")
            val kind = when {
                warningClass.containsMatchIn(element.className()) -> NoticeKind.Error
                successClass.containsMatchIn(element.className()) -> NoticeKind.Success
                else -> NoticeKind.Info
            }
            if (text.isEmpty()) return emptyList()
            return listOf(AdminBlock.Notice(title?.text()?.trim().orEmpty(), text, kind)) + readLinks(element.select("a[href]"))
        }

        private fun readTabs(element: Element): AdminBlock.Tabs? {
            val tabs =
                element.select(".tab").mapNotNull { tab -> tab.selectFirst("a[href]")?.let { link(it, path) }?.let { it to tab.hasClass("active-true") } }
            return AdminBlock.Tabs(tabs.map { it.first }, tabs.indexOfFirst { it.second }).takeIf { tabs.size > 1 }
        }

        private fun readStepper(element: Element): AdminBlock.Stepper? {
            val all = element.select(".dropdowncontent a[href]").mapNotNull { a -> link(a, path) }
            val title = element.selectFirst(".dropdowncontent .active-true")?.text() ?: element.selectFirst(".prevnextTitle")?.text()
            fun step(name: String) = element.selectFirst(".$name a[href]")?.let { link(it, path) }
            return AdminBlock.Stepper(title?.trim().orEmpty(), step("prevnextPrev"), step("prevnextNext"), all).takeIf {
                all.isNotEmpty() || it.previous != null || it.next != null
            }
        }

        /** Every choice leads to the same page with another content. */
        private fun readPicker(element: Element): AdminBlock.Stepper? {
            val all = element.select(".dropdowncontent a[href]").mapNotNull { link(it, path) }.distinctBy(AdminLink::target)
            val title = element.selectFirst(".label")?.text()?.trim().orEmpty()
            return AdminBlock.Stepper(title, previous = null, next = null, all).takeIf { all.isNotEmpty() }
        }

        private fun readForm(element: Element): List<AdminBlock> {
            val parsed = PageFormParser.parse(element, path).corrected(element)
            // Only counted among those of the same name, so that what was typed stays if another form comes or goes.
            val name = parsed.id.ifEmpty { "form" }
            val key = name + forms.count { it == name }.let { if (it == 0) "" else "$it" }
            forms += name
            val reader = Reader(path, element, parsed)
            val content = reader.walk(element).merged()
            // The website also uses forms for the layout of pages without anything to change.
            if (parsed.fields.isEmpty() && parsed.buttons.isEmpty()) return content
            return listOf(
                AdminBlock.Form(key, parsed, content, reader.errors, hasUpload = element.select("input[type=file]").isNotEmpty()),
            )
        }

        private fun readFormRow(row: Element): List<AdminBlock> {
            val label = row.selectFirst(".formlabel")?.text()?.trim().orEmpty()
            val inputs = row.select("input[name], select[name], textarea[name]").filter { field(it) != null }
            if (row.selectFirst(".searchbox, table") != null) return walk(row.selectFirst(".formfield") ?: row)
            row.selectFirst(".dropdownselect:has(a[href])")?.let(::readPicker)?.let { return listOf(AdminBlock.Heading(label), it) }
            if (row.selectFirst(".formfield, .formhelp") == null) return listOf(AdminBlock.Heading(label)).filter { it.text.isNotEmpty() }
            if (inputs.isEmpty()) {
                if (row.selectFirst("button, input[type=submit]") != null) return emptyList()
                val texts = row.children().filterNot { it.hasClass("formlabel") }.map { it.tidyText() }.filter(String::isNotEmpty)
                return listOf(AdminBlock.Info(label, texts.joinToString("\n"))).filter { it.text.isNotEmpty() }
            }
            val all = inputs.mapIndexedNotNull { index, input -> readField(input, label.takeIf { index == 0 }, row) }
            val error =
                row.select("[class]").find {
                    errorClass.containsMatchIn(it.className()) && !it.hasClass("hidden") && it.tagName() !in fieldTags && it.text().isNotBlank()
                }
            if (error != null) all.firstOrNull()?.let { errors[it.name] = error.text().trim() }
            val main = all.firstOrNull() ?: return emptyList()
            val (followUps, others) = all.drop(1).partition { it.dependsOn != null }
            return listOf(main.copy(followUps = followUps)) + others
        }

        private fun field(input: Element) = fields?.fields?.find { it.name == input.attr("name") && input.attr("type") != "hidden" }

        /** [rowLabel] is given to the first field of a [row], which its help is about as well. */
        private fun readField(input: Element, rowLabel: String? = null, row: Element? = null): AdminBlock.Field? {
            val field = field(input) ?: return null
            if (!seen.add(field.name)) return null
            val own = form?.select("label")?.find { input.id().isNotEmpty() && it.attr("for") == input.id() }?.text()?.trim().orEmpty()
            val near = input.parent()?.select("label")?.firstOrNull { it.attr("for").isEmpty() }?.text()?.trim().orEmpty()
            val choice = if (row == null || rowLabel != null) null else choiceAbove(input)
            val position = numbered.find(field.name)?.groupValues?.get(1)?.toInt()?.let { "${field.label} ${it + 1}" }.orEmpty()
            val label = listOf(rowLabel.orEmpty(), own, near, choice?.second.orEmpty(), input.attr("placeholder"), position, field.label)
                .firstOrNull(String::isNotEmpty) ?: field.name
            val help = row?.select(".formhelp").orEmpty()
                .filter { rowLabel != null && !it.hasClass("hideable") && it.parent()?.let { parent -> parent == row || parent.hasClass("formfield") } == true }
                .map { it.tidyText() }
            // What the user could choose here if it were not already the case.
            val state = row?.select("label.disabled").orEmpty().filter { rowLabel != null }.map { it.tidyText() }
            val format = if (input.attr("data-ui") == "datetime") "Format: TT.MM.JJJJ HH:MM" else ""
            val note = field.options.singleOrNull()?.takeIf { field.kind == FieldKind.Checkbox && rowLabel != null }?.text.orEmpty()
                .removePrefix("Ja, ").replaceFirstChar(Char::uppercase)
            val texts = (state + help + format).filter(String::isNotEmpty).joinToString("\n")
            return AdminBlock.Field(field.name, label, note.takeIf { addsTo(label, it) }.orEmpty(), texts, dependsOn = choice?.first)
        }

        /** The value and the text of the option that [input] is only there for. */
        private fun choiceAbove(input: Element): Pair<String, String>? {
            val area = input.closest(".forminput") ?: return null
            val choice = area.select("input[type=radio], input[type=checkbox]").firstOrNull { it.attr("name") != input.attr("name") } ?: return null
            val waits = input.hasAttr("disabled") || input.parents().any { it.hasClass("hidden") }
            if (!waits && !(choice.attr("type") == "radio" && choice.hasAttr("checked"))) return null
            val text = area.select("label").find { it.attr("for") == choice.id() }?.text()?.trim().orEmpty()
            return choice.attr("value").ifEmpty { "on" } to text
        }

        private fun readTable(table: Element): AdminBlock? {
            val sections = table.children()
            val head = sections.filter { it.tagName() == "thead" }.flatMap(Element::children).lastOrNull()
            val bodyRows = sections.filter { it.tagName() == "tbody" }.flatMap(Element::children)
            val headRow = head ?: bodyRows.firstOrNull()?.takeIf { row -> row.children().let { it.size > 1 && it.all { cell -> cell.tagName() == "th" } } }
            val rows = if (head == null && headRow != null) bodyRows.drop(1) else bodyRows
            // A single cell across all columns is a heading, or says that there is nothing.
            val isSingle = { row: Element -> row.children().size == 1 && row.child(0).span > 1 }
            val width = (rows.filterNot(isSingle) + listOfNotNull(headRow)).maxOfOrNull { row -> row.children().sumOf { it.span } } ?: 1
            // The column that each position belongs to.
            val headers = headRow?.children()?.flatMapIndexed { index, cell -> List(cell.span) { index } }.orEmpty()
            val columnAt = List(width) { headers.getOrNull(it) ?: (headers.size + it) }
            val columns = columnAt.distinct().map { index ->
                val cell = headRow?.children()?.getOrNull(index)
                val sort = cell?.selectFirst("a[href]")
                AdminColumn(cell?.tidyText().orEmpty(), sort?.let { link(it, path) }?.takeIf { it.risk == Risk.None }, sort?.hasClass("sort-aktiv") == true)
            }
            val indexes = columnAt.distinct()
            val all = rows.map { row ->
                val cells = MutableList(columns.size) { AdminCell() }
                var position = 0
                row.children().forEach { element ->
                    val index = indexes.indexOf(columnAt.getOrElse(position) { columnAt.last() })
                    cells[index] = cells[index] + readCell(element)
                    position += element.span
                }
                AdminRow(cells, isHeading = isSingle(row) && row.select("input, select, a").isEmpty()) to row
            }
            val (headings, entries) = all.partition { it.first.isHeading }
            if (entries.isEmpty()) return headings.joinToString("\n") { it.second.text().trim() }.takeIf(String::isNotEmpty)?.let(AdminBlock::Paragraph)
            // The deadline of a match usually repeats its kick-off.
            fun repeatsLast(index: Int) =
                index > 0 && columns[index].title == "Tipptermin" && entries.all { it.first.cells[index] == it.first.cells[index - 1] }
            val used = columns.indices.filter { index ->
                columns[index].title !in setOf("Nr.", "#") && entries.any { !it.first.cells[index].isEmpty } && !repeatsLast(index)
            }
            if (used.isEmpty()) return null
            val shown = used.map(columns::get)
            val titleColumn = shown.indexOfFirst { titleColumns.matches(it.title) }.coerceAtLeast(0)
            val lines = all.map { (row, element) ->
                if (row.isHeading) {
                    row.copy(cells = used.indices.map { AdminCell(if (it == 0) element.text().trim() else "") })
                } else {
                    finish(row.copy(cells = used.map(row.cells::get)), element, titleColumn)
                }
            }
            return AdminBlock.Table(shown, lines, titleColumn)
        }

        /** A row that leads to a single page is one big link. */
        private fun finish(row: AdminRow, element: Element, titleColumn: Int): AdminRow {
            val subject = row.cells[titleColumn].text.ifEmpty { row.cells.firstOrNull { it.text.isNotEmpty() }?.text }?.substringBefore('\n')?.takeIf(
                String::isNotEmpty,
            )
            val own = link(element.attr("data-url"), subject.orEmpty(), path, subject)?.copy(isArchive = "archiviert" in element.text().lowercase())
            val cells = row.cells.map { cell -> cell.copy(links = cell.links.map { it.copy(subject = subject) }) }
            val only = cells.flatMap(AdminCell::links).singleOrNull()?.takeIf {
                own == null && it.risk == Risk.None && cells.all { cell -> cell.fields.isEmpty() }
            }
            if (only == null) return row.copy(cells = cells, link = own)
            return row.copy(cells = cells.map { it.copy(links = emptyList()) }, link = only)
        }

        private fun readCell(cell: Element): AdminCell {
            // Those in a table inside of the cell belong to its own cells.
            fun own(query: String) = cell.select(query).filter { it.closest("td, th") == cell }
            val names = own("input[name], select[name], textarea[name]").filter { field(it) != null }.map { input ->
                seen += input.attr("name")
                FieldRef(input.attr("name"), input.attr("value").ifEmpty { "on" }.takeIf { input.attr("type") in setOf("radio", "checkbox") })
            }
            return AdminCell(
                cell.tidyText(),
                names.distinct(),
                own("a[href]").mapNotNull { link(it, path) },
                cell.selectFirst("table")?.let(::readTable) as? AdminBlock.Table,
            )
        }

        /** Two teams share one column. */
        private operator fun AdminCell.plus(other: AdminCell) = AdminCell(
            text = listOf(text, other.text).filter(String::isNotEmpty).joinToString(" – "),
            fields = fields + other.fields,
            links = links + other.links,
            table = table ?: other.table,
        )
    }

    /** What [PageFormParser] does not look at, because other pages do not need it. */
    private fun PageForm.corrected(element: Element): PageForm {
        val inputs = element.select("input[name], select[name]")
        val lists = inputs.filter { it.tagName() == "select" && it.hasAttr("multiple") }.associateBy { it.attr("name") }
        return copy(
            action = local(element.attr("action")).takeIf { "://" in element.attr("action") } ?: action,
            // A browser does not send them either.
            hidden = inputs.filter { it.attr("type") == "hidden" && !it.hasAttr("disabled") }.map { it.attr("name") to it.attr("value") },
            fields = fields.map { field ->
                val list = lists[field.name]
                when {
                    list != null -> field.copy(kind = FieldKind.Checkbox, values = list.select("option[selected]").map { it.attr("value") })

                    field.kind == FieldKind.Checkbox || field.kind == FieldKind.Radio -> field.copy(
                        options = inputs.filter { it.attr("name") == field.name && it.attr("type") in setOf("radio", "checkbox") }
                            .mapIndexed { index, input -> field.options[index].copy(text = optionText(input, element)) },
                    )

                    else -> field
                }
            },
        )
    }

    /** The label next to it, because the one of the whole row is not about this option. In a table, only the row tells what is ticked. */
    private fun optionText(input: Element, form: Element): String {
        val labels = form.select("label").filter { input.id().isNotEmpty() && it.attr("for") == input.id() }
        return (labels.lastOrNull { it.closest(".formlabel") == null } ?: input.closest("label"))?.text()?.trim().orEmpty()
            .ifEmpty { input.closest("tr")?.children()?.map { it.tidyText() }?.firstOrNull { text -> text.any(Char::isLetter) }.orEmpty() }
            .ifEmpty { labels.firstOrNull()?.text()?.trim().orEmpty() }
    }

    private val Element.span: Int get() = attr("colspan").toIntOrNull()?.coerceIn(1, 20) ?: 1
}

private val fillers = setOf("ja", "aktiv", "aktivieren", "anzeigen", "ermitteln", "versenden", "sichtbar")

/** Whether [note] tells more than [label] does. */
private fun addsTo(label: String, note: String): Boolean {
    fun words(text: String) = text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter(String::isNotEmpty)
    return (words(note) - words(label).toSet() - fillers).isNotEmpty()
}

/** The text without what the app shows in another way. Paragraphs start in a new line. */
private fun Element.tidyText(): String {
    val copy = clone()
    copy.select("script, style, select, textarea, button, table, .hidden").remove()
    copy.select("br, p, li, div").forEach { it.after(TextNode(LINE_END)) }
    return copy.text().replace('\u00a0', ' ').split(LINE_END).map { it.replace(whitespace, " ").trim() }.filter(String::isNotEmpty).joinToString("\n")
}

/** Survives where line breaks do not. */
private const val LINE_END = "\u0001"

private fun String.tidy(): String = replace('\u00a0', ' ').lines().joinToString("\n") { it.replace(whitespace, " ").trim() }.trim()
