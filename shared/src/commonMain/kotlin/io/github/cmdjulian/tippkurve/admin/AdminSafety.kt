package io.github.cmdjulian.tippkurve.admin

import io.github.cmdjulian.tippkurve.kicktipp.FieldKind
import io.github.cmdjulian.tippkurve.kicktipp.FormButton
import io.github.cmdjulian.tippkurve.kicktipp.FormField

/** Decides what the user has to confirm first. Kicktipp's admin area is not documented, so whatever is not known to be harmless counts as risky. */
internal object AdminSafety {
    private val destructiveWords = Regex(
        "entfern|l(ö|oe)sch|leeren|zur(ü|ue)cksetz|reset|delete|remove|ausschlie|ablehn|verwerf|beenden|k(ü|ue)ndig|stornier|deaktivier|sperren",
        RegexOption.IGNORE_CASE,
    )
    private val lossWords = Regex("l(ö|oe)sch|entfern|verloren", RegexOption.IGNORE_CASE)
    private val savingWords = Regex("speicher|übernehm|änder(n|ung)", RegexOption.IGNORE_CASE)
    private val cancelButtons = Regex("^(zurück|abbrechen)\\b.*", RegexOption.IGNORE_CASE)
    private val harmlessButtons = Regex("^(weiter|suchen?|filtern|anzeigen|auswählen|vorschau)\\b.*", RegexOption.IGNORE_CASE)

    /** Lists, and forms that change nothing before they are sent. */
    private val viewingPages = Regex(".*(liste|listepassiv|aendern|anlegen|auswahl|anzeigen|einstellungen|verwaltung|suche|uebersicht)")
    private val knownPages = setOf(
        "",
        "spielregel",
        "gruppierungen",
        "chats",
        "sprachen",
        "rechtliches",
        "impressum",
        "datenschutz",
        "datenschutzvertrag",
        "tippsnachtragen",
        "teams",
    )
    private val viewingParameters = Regex("\\w*(Id|Index)|bonus|sortierungNach|sortDirection|ansicht|seite|page", RegexOption.IGNORE_CASE)

    /** The new name of a group also changes the address of all its pages, and that only a few times a year. */
    fun movesGroup(page: String): Boolean = page.startsWith("tipprundenameaendern")

    fun isDestructive(text: String): Boolean = destructiveWords.containsMatchIn(text)

    /** [page] is what comes after the address of the admin area, with its parameters. */
    fun riskOfLink(text: String, page: String): Risk {
        val name = page.substringBefore('?').trim('/')
        val parameters = page.substringAfter('?', "").split('&').filter(String::isNotEmpty).map { it.substringBefore('=') }
        return when {
            isDestructive(text) || isDestructive(page) -> Risk.Destructive
            (name in knownPages || viewingPages.matches(name)) && parameters.all(viewingParameters::matches) -> Risk.None
            else -> Risk.Unknown
        }
    }

    /** Whether [button] stores what a page shows, unlike one that creates, sends or deletes something. */
    fun isSaving(button: FormButton): Boolean = savingWords.containsMatchIn(button.text) && !isDestructive(button.text)

    /** [page] and [action] are the pages with the form and behind it. */
    fun riskOfButton(button: FormButton?, isPost: Boolean, page: String, action: String): Risk = when {
        button != null && (isDestructive(button.text) || isDestructive(button.name)) -> Risk.Destructive
        button != null && cancelButtons.matches(button.text) -> Risk.None
        isDestructive(page) || isDestructive(action) -> Risk.Destructive
        button != null && harmlessButtons.matches(button.text) -> Risk.None
        movesGroup(page) -> Risk.Unknown
        !isPost -> riskOfLink("", action)
        button != null && isSaving(button) -> Risk.None
        else -> Risk.Unknown
    }

    /** Why changing [field] to [values] cannot be undone, for example because messages get lost. Null if it can. */
    fun lossBy(field: FormField, help: String, values: List<String>): String? {
        val added = field.options.filter { it.value in values && it.value !in field.values }.map { it.text }
        return when {
            field.kind == FieldKind.Checkbox && field.values.any { it !in values } && lossWords.containsMatchIn(help) -> help
            field.kind != FieldKind.Text && field.kind != FieldKind.Multiline -> added.find(::isDestructive)
            else -> null
        }
    }
}
