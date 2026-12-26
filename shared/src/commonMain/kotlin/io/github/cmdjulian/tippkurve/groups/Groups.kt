package io.github.cmdjulian.tippkurve.groups

import io.github.cmdjulian.tippkurve.kicktipp.Community
import io.github.cmdjulian.tippkurve.kicktipp.FormField
import io.github.cmdjulian.tippkurve.kicktipp.PageForm

/** What people can tip on. [id] is only known to Kicktipp and changes every season. */
internal data class Competition(val id: String, val name: String)

internal data class CompetitionSection(val title: String, val competitions: List<Competition>)

/** The form for a new group. [competitionField] is the hidden field for the one that is picked from [sections]. */
internal data class CreatePage(val form: PageForm, val competitionField: String?, val sections: List<CompetitionSection>)

/** A group that Kicktipp presents to everybody. */
internal data class OpenGroup(val slug: String, val title: String, val subtitle: String, val description: String)

/** [next] is the path of the next page, or null at the end. */
internal data class OpenGroups(val groups: List<OpenGroup>, val next: String?)

/** A link to a group. [query] may contain an invitation. */
internal data class GroupLink(val slug: String, val query: String? = null)

/** What Kicktipp says about a form that was sent. [byField] belongs next to the field with that name. */
internal data class PageMessages(
    val errors: List<String> = emptyList(),
    val byField: Map<String, String> = emptyMap(),
    val notices: List<String> = emptyList(),
) {
    val hasErrors: Boolean get() = errors.isNotEmpty() || byField.isNotEmpty()
}

/** Where a group asks new members for whatever it needs. [form] is null if Kicktipp does not let the user in. */
internal data class JoinPage(val slug: String, val name: String?, val text: String, val form: PageForm?, val messages: PageMessages)

/** What became of a form that changes the groups of the user. */
internal sealed interface GroupsAnswer<out T> {
    /** The user is a member of [community], according to Kicktipp's own list. */
    data class Joined(val community: Community) : GroupsAnswer<Nothing>

    /** The list does not contain the group. [page] is the form as Kicktipp shows it now, if it still does. */
    data class NotJoined<T>(val messages: PageMessages, val page: T?) : GroupsAnswer<T>

    /** The connection broke at a point where Kicktipp may have accepted everything. */
    data object Unclear : GroupsAnswer<Nothing>
}

internal enum class SendStep { Editing, Confirming, Sending }

/** A form of Kicktipp while the user fills it in. [values] only contains what was changed. */
internal data class FormState(
    val form: PageForm,
    val values: Map<String, List<String>> = emptyMap(),
    val messages: PageMessages = PageMessages(),
    val step: SendStep = SendStep.Editing,
    /** Why it was not sent, or what is unclear about it. */
    val failure: String? = null,
) {
    fun valuesOf(field: FormField): List<String> = values[field.name] ?: field.values

    fun valueOf(name: String): String = values[name]?.firstOrNull() ?: form.fields.find { it.name == name }?.value ?: form.hidden.toMap()[name].orEmpty()

    /** What is on its way can no longer be changed. */
    fun edit(name: String, newValues: List<String>): FormState = unlessSending {
        copy(
            values = values + (name to newValues),
            messages = messages.copy(byField = messages.byField - name),
            step = SendStep.Editing,
            failure = null,
        )
    }

    fun unlessSending(change: FormState.() -> FormState): FormState = if (step == SendStep.Sending) this else change()

    /** The same input in a form that Kicktipp has just shown again, as far as that one still offers it. */
    fun movedTo(newForm: PageForm): FormState = copy(
        form = newForm,
        values = values.filter { (name, chosen) -> newForm.filledIn(mapOf(name to chosen), button = null) != null },
    )
}
