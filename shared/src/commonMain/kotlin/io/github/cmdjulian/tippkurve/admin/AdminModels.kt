package io.github.cmdjulian.tippkurve.admin

import io.github.cmdjulian.tippkurve.kicktipp.FormField
import io.github.cmdjulian.tippkurve.kicktipp.PageForm

/** What may happen as soon as a link is opened or a button is pressed. */
internal enum class Risk { None, Unknown, Destructive }

/** [target] is a path below the admin area, or a whole address if [isExternal], which only a browser may open. */
internal data class AdminLink(
    val text: String,
    val target: String,
    val risk: Risk = Risk.None,
    val isExternal: Boolean = false,
    /** Whether it creates something. */
    val isAdd: Boolean = false,
    /** Kicktipp keeps showing an archived season until it is told to close it. */
    val isArchive: Boolean = false,
    /** What the page behind it is about, such as the name of a member. */
    val subject: String? = null,
)

internal enum class NoticeKind { Info, Success, Error }

/** The field [name], or only its [option] if the options are spread over the rows of a table. */
internal data class FieldRef(val name: String, val option: String? = null)

/** [table] is what Kicktipp explains with a table inside of the cell. */
internal data class AdminCell(
    val text: String = "",
    val fields: List<FieldRef> = emptyList(),
    val links: List<AdminLink> = emptyList(),
    val table: AdminBlock.Table? = null,
) {
    val isEmpty: Boolean get() = text.isEmpty() && fields.isEmpty() && links.isEmpty() && table == null
}

internal data class AdminColumn(val title: String, val sort: AdminLink? = null, val isSorted: Boolean = false)

internal data class AdminRow(val cells: List<AdminCell>, val link: AdminLink? = null, val isHeading: Boolean = false)

internal sealed interface AdminBlock {
    data class Heading(val text: String) : AdminBlock

    data class Paragraph(val text: String) : AdminBlock

    data class Notice(val title: String, val text: String, val kind: NoticeKind) : AdminBlock

    /** Something that this page only shows. */
    data class Info(val label: String, val text: String) : AdminBlock

    data class Links(val links: List<AdminLink>) : AdminBlock

    data class Tabs(val tabs: List<AdminLink>, val selected: Int) : AdminBlock

    /** Leads through pages of the same kind, such as the matchdays. */
    data class Stepper(val title: String, val previous: AdminLink?, val next: AdminLink?, val all: List<AdminLink>) : AdminBlock

    /** Every row has one cell for each of [columns]. [titleColumn] tells what a row is about. */
    data class Table(val columns: List<AdminColumn>, val rows: List<AdminRow>, val titleColumn: Int = 0) : AdminBlock

    /** A question of the form around it. [followUps] belong to one of its options and only count while that is chosen. */
    data class Field(
        val name: String,
        val label: String,
        val note: String = "",
        val help: String = "",
        /** The option of the field above that asks for this one. */
        val dependsOn: String? = null,
        val followUps: List<Field> = emptyList(),
    ) : AdminBlock

    /** [errors] are what Kicktipp says about single fields, by name. */
    data class Form(
        val key: String,
        val form: PageForm,
        val content: List<AdminBlock>,
        val errors: Map<String, String> = emptyMap(),
        /** A file can only be picked in a browser. */
        val hasUpload: Boolean = false,
    ) : AdminBlock {
        fun field(name: String): FormField? = form.fields.find { it.name == name }

        /** The questions with those that depend on them. */
        val followUps: List<Pair<Field, Field>> by lazy { content.fields().flatMap { field -> field.followUps.map { field to it } } }

        private fun List<AdminBlock>.fields(): List<Field> = filterIsInstance<Field>()
    }
}

/** A page of the admin area without the rest of the website. [menu] leads to all other pages. */
internal data class AdminContent(val path: String, val title: String, val blocks: List<AdminBlock>, val menu: List<AdminLink>) {
    val forms: List<AdminBlock.Form> get() = blocks.filterIsInstance<AdminBlock.Form>()
    val notices: List<AdminBlock.Notice> get() = blocks.filterIsInstance<AdminBlock.Notice>() +
        forms.flatMap { it.content.filterIsInstance<AdminBlock.Notice>() }
    val hasErrors: Boolean get() = forms.any { it.errors.isNotEmpty() } || notices.any { it.kind == NoticeKind.Error }

    fun form(key: String): AdminBlock.Form? = forms.find { it.key == key }
}
