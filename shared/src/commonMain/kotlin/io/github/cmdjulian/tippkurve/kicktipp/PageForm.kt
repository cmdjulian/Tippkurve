package io.github.cmdjulian.tippkurve.kicktipp

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element
import io.github.cmdjulian.tippkurve.login.KICKTIPP_URL

internal enum class FieldKind { Text, Multiline, Select, Radio, Checkbox }

internal data class FieldOption(val value: String, val text: String, val help: String = "")

/**
 * One question of a form on Kicktipp. [values] is what is entered or picked, so it is empty for a box that is not ticked.
 * [isEnabled] is false for a field that a browser would not send, such as a password that another choice asks for.
 */
internal data class FormField(
    val name: String,
    val kind: FieldKind,
    val label: String,
    val help: String,
    val values: List<String>,
    val options: List<FieldOption> = emptyList(),
    val maxLength: Int? = null,
    val isNumber: Boolean = false,
    val isEnabled: Boolean = true,
) {
    val value: String get() = values.firstOrNull().orEmpty()
}

internal data class FormButton(val name: String, val value: String, val text: String)

/**
 * Any form of Kicktipp, with everything it contains, so that fields the app does not know are sent back unchanged.
 * [action] is a path on Kicktipp. Only the one of [buttons] that is pressed is sent, like in a browser.
 */
internal data class PageForm(
    val id: String,
    val action: String,
    val isPost: Boolean,
    val hidden: List<Pair<String, String>>,
    val fields: List<FormField>,
    val buttons: List<FormButton>,
) {
    /**
     * What a browser would send after [changes] by field name. Null if the form does not have one of the fields or options,
     * so that nothing is ever sent that Kicktipp did not offer.
     */
    fun filledIn(changes: Map<String, List<String>>, button: FormButton? = buttons.firstOrNull()): List<Pair<String, String>>? {
        val known = fields.associateBy(FormField::name)
        val isPossible = changes.all { (name, values) ->
            val field = known[name] ?: return@all name in hidden.map { it.first } && values.size == 1
            field.options.isEmpty() || field.options.map(FieldOption::value).containsAll(values)
        }
        if (!isPossible) return null
        return hidden.map { (name, value) -> name to (changes[name]?.single() ?: value) } +
            fields.filter { it.isEnabled || it.name in changes }.flatMap { field -> (changes[field.name] ?: field.values).map { field.name to it } } +
            listOfNotNull(button?.takeIf { it.name.isNotEmpty() }?.let { it.name to it.value })
    }
}

/** A page together with the path that Kicktipp led to, which can differ from the one that was asked for. */
internal data class KicktippPage(val path: String, val html: String)

internal object PageFormParser {
    /** The form with [id] on the page at [path], or null if Kicktipp does not show it. */
    fun form(html: String, id: String, path: String): PageForm? = Ksoup.parse(html).getElementById(id)?.let { parse(it, path) }

    /** All forms in the content of the page at [path]. */
    fun forms(html: String, path: String): List<PageForm> = Ksoup.parse(html).select(".pagecontent form").map { parse(it, path) }

    fun parse(form: Element, path: String): PageForm {
        val inputs = form.select("input[name], select[name], textarea[name]")
        val (hidden, visible) = inputs.partition { it.type == "hidden" }
        val named = visible.filterNot { it.type in setOf("submit", "button", "image", "reset", "file") }.groupBy { it.attr("name") }
        return PageForm(
            id = form.id(),
            action = resolve(form.attr("action"), path),
            isPost = form.attr("method").equals("post", ignoreCase = true),
            hidden = hidden.map { it.attr("name") to it.attr("value") },
            fields = named.map { (name, elements) -> field(name, elements, form) },
            buttons = form.select("button:not([type=button]):not([type=reset]), input[type=submit]").map {
                FormButton(it.attr("name"), it.attr("value"), it.text().trim().ifEmpty { it.attr("value") })
            },
        )
    }

    private fun field(name: String, elements: List<Element>, form: Element): FormField {
        val first = elements.first()
        val row = first.closest(".formrow")
        val kind = when {
            first.tagName() == "select" -> FieldKind.Select
            first.tagName() == "textarea" -> FieldKind.Multiline
            first.type == "radio" -> FieldKind.Radio
            first.type == "checkbox" -> FieldKind.Checkbox
            else -> FieldKind.Text
        }
        val options = when (kind) {
            FieldKind.Select -> first.select("option").map { FieldOption(it.attr("value"), it.text().trim()) }

            FieldKind.Radio, FieldKind.Checkbox -> elements.map { option ->
                val help = option.closest(".forminput")?.nextElementSibling()?.takeIf { kind == FieldKind.Radio && it.hasClass("formhelp") }
                FieldOption(option.attr("value").ifEmpty { "on" }, labelOf(option, form), help?.text()?.trim().orEmpty())
            }

            else -> emptyList()
        }
        val values = when (kind) {
            FieldKind.Select -> (first.select("option[selected]").ifEmpty { first.select("option").take(1) }).map { it.attr("value") }
            FieldKind.Radio, FieldKind.Checkbox -> elements.filter { it.hasAttr("checked") }.map { it.attr("value").ifEmpty { "on" } }
            FieldKind.Multiline -> listOf(first.wholeText().trim())
            FieldKind.Text -> listOf(first.attr("value"))
        }
        return FormField(
            name = name,
            kind = kind,
            label = row?.selectFirst(".formlabel")?.text()?.trim().orEmpty().ifEmpty { labelOf(first, form) },
            help = row?.selectFirst(".formfield")?.children()?.filter { it.hasClass("formhelp") }?.map { it.text().trim() }
                // What explains a single option belongs there.
                ?.filter { text -> options.none { it.help == text } }?.joinToString(" ")?.trim().orEmpty(),
            values = values,
            options = options,
            maxLength = first.attr("maxlength").toIntOrNull(),
            isNumber = first.attr("inputmode") == "numeric" || first.type == "number",
            isEnabled = elements.any { !it.hasAttr("disabled") },
        )
    }

    private fun labelOf(input: Element, form: Element): String =
        input.id().takeIf(String::isNotEmpty)?.let { id -> form.select("label").find { it.attr("for") == id } }?.text()?.trim().orEmpty()

    private val Element.type: String get() = if (tagName() == "input") attr("type").lowercase() else ""

    /** Like a browser: a link without a slash at the start belongs next to the page at [path]. */
    fun resolve(link: String, path: String): String = when {
        link.isEmpty() -> path

        // Links to other sites stay as they are, and KicktippHttp refuses to send anything there.
        "://" in link.substringBefore('?') -> if (link.startsWith("$KICKTIPP_URL/")) link.removePrefix(KICKTIPP_URL) else link

        link.startsWith("/") -> link

        link.startsWith("?") -> path.substringBefore('?') + link

        else -> path.substringBefore('?').substringBeforeLast('/') + "/" + link
    }
}
