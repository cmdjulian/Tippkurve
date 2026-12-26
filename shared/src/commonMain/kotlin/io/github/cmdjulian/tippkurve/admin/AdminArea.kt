package io.github.cmdjulian.tippkurve.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.cmdjulian.tippkurve.kicktipp.FormButton
import io.github.cmdjulian.tippkurve.kicktipp.FormField
import io.github.cmdjulian.tippkurve.kicktipp.KicktippException
import io.github.cmdjulian.tippkurve.kicktipp.PageForm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the user has changed but not sent, by form and field. */
internal typealias Drafts = Map<String, Map<String, List<String>>>

/** [isAnswer] is true for a page that only a form leads to, so that it cannot be loaded again. */
internal data class AdminVisit(
    val link: AdminLink,
    val page: AdminContent? = null,
    val drafts: Drafts = emptyMap(),
    val isAnswer: Boolean = false,
    /** Whether Kicktipp was asked for it. What a risky link does must not happen again without another confirmation. */
    val isRequested: Boolean = false,
) {
    val isRepeatable: Boolean get() = !isAnswer && (link.risk == Risk.None || !isRequested)
}

/** Something to confirm. [items] names what it is about. */
internal class AdminQuestion(
    val title: String,
    val text: String,
    val items: List<String> = emptyList(),
    val confirm: String,
    val isDestructive: Boolean = true,
    val onConfirm: () -> Unit,
)

internal data class AdminMessage(val text: String, val kind: NoticeKind)

/** [visits] starts with the overview and ends with the open page. */
internal data class AdminState(
    val visits: List<AdminVisit>,
    val isLoading: Boolean = false,
    val isSending: Boolean = false,
    /** Why the open page could not be loaded. */
    val error: String? = null,
    val message: AdminMessage? = null,
    /** What Kicktipp did not like about the last changes, by field. */
    val fieldErrors: Map<String, String> = emptyMap(),
    val question: AdminQuestion? = null,
    val isSessionExpired: Boolean = false,
) {
    val visit: AdminVisit get() = visits.last()
    val isOverview: Boolean get() = visits.size == 1
    val changes: Int get() = visit.page?.forms.orEmpty().sumOf(::changesOf)

    /** What was changed in [form] and still counts after the choices that were made. */
    fun changesOf(form: AdminBlock.Form): Int = visit.drafts[form.key].orEmpty().let { drafts -> form.effective(drafts).keys.count(drafts::containsKey) }

    /** The next form that the check mark sends. */
    val unsaved: AdminBlock.Form? get() = visit.page?.forms.orEmpty().find { it.isSaving && changesOf(it) > 0 }
}

/** The values that [drafts] lead to. */
internal fun AdminBlock.Form.valuesOf(name: String, drafts: Map<String, List<String>>): List<String> = drafts[name] ?: field(name)?.values.orEmpty()

/** Whether the choice that asks for [followUp] is made. */
internal fun AdminBlock.Form.isAsked(parent: AdminBlock.Field, followUp: AdminBlock.Field, drafts: Map<String, List<String>>): Boolean =
    followUp.dependsOn == null || followUp.dependsOn in valuesOf(parent.name, drafts)

/** What has to be sent like in a browser: also a field that a new choice brings up, but not one that is no longer asked for. */
internal fun AdminBlock.Form.effective(drafts: Map<String, List<String>>): Map<String, List<String>> {
    val (asked, ignored) = followUps.partition { (parent, followUp) -> isAsked(parent, followUp, drafts) }
    val broughtUp = asked.mapNotNull { (_, followUp) -> field(followUp.name)?.takeIf { !it.isEnabled && it.name !in drafts } }
    return drafts - ignored.map { it.second.name }.toSet() + (if (drafts.isEmpty()) emptyList() else broughtUp).associate { it.name to it.values }
}

/** Whether pressing the main button only stores what the page shows. All others create, send or delete something. */
internal val AdminBlock.Form.savingButton: FormButton? get() = form.buttons.firstOrNull()?.takeIf(AdminSafety::isSaving)

/** Without any button, the website sends the form as soon as something is chosen. */
internal val AdminBlock.Form.isSaving: Boolean get() = savingButton != null || form.buttons.isEmpty()

/**
 * Leads through the admin area of the group [community]. Changes are collected until the user sends them, and then compared
 * with what Kicktipp has stored. Must only be used on the main thread.
 */
internal class AdminArea(
    private val scope: CoroutineScope,
    private val community: String,
    private val groupName: String,
    private val repository: AdminRepository,
) {
    private val start = AdminState(listOf(AdminVisit(AdminLink("Spielleiter", "/$community/spielleiter/"))))
    private val mutableState = MutableStateFlow(start)
    val state: StateFlow<AdminState> = mutableState.asStateFlow()
    private val current get() = mutableState.value
    private var loading: Job? = null
    private var sending: Job? = null

    /** After signing out, because the next user must not see anything of this one. */
    fun forget() {
        loading?.cancel()
        sending?.cancel()
        mutableState.value = start
    }

    /** Loads the open page again and keeps what was changed on it, unless that could do something a second time. */
    fun refresh() {
        if (current.isSending || !current.visit.isRepeatable) return
        load()
    }

    /** Like [refresh] because the user wants it, who can also confirm that a risky link is followed again. */
    fun retry() {
        val visit = current.visit
        if (current.isSending || current.isLoading || visit.isAnswer) return
        if (visit.isRepeatable) return load()
        ask(
            AdminQuestion(
                "${visit.link.text}?",
                "Kicktipp hat das vielleicht schon ausgeführt und könnte es noch einmal tun.",
                subjects(visit.link),
                "Noch einmal",
                isDestructive = visit.link.risk == Risk.Destructive,
                onConfirm = ::load,
            ),
        )
    }

    private fun load() {
        loading?.cancel()
        replace(current.visit.copy(isRequested = true))
        mutableState.update { it.copy(isLoading = true, error = null) }
        loading = scope.launch {
            try {
                val page = load(current.visit.link)
                show(page)
                settle(page)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = describe(e)
                mutableState.update { it.copy(error = reason, isLoading = false) }
            }
        }
    }

    /** After a risky link, Kicktipp often leads to a list, which is safe to load again. */
    private fun settle(page: AdminContent) {
        val link = current.visit.link
        if (link.risk == Risk.None || page.path.substringBefore('?') == link.target.substringBefore('?')) return
        val risk = AdminSafety.riskOfLink(page.title, adminPage(page.path, community).orEmpty())
        if (risk == Risk.None) replace(current.visit.copy(link = link.copy(text = page.title, target = page.path, risk = risk)))
    }

    private suspend fun load(link: AdminLink) = repository.open(link.target, link.isArchive)

    private fun show(page: AdminContent, drafts: Drafts = current.visit.drafts) {
        val possible = drafts.mapValues { (key, changes) ->
            changes.filter { (name, values) -> page.form(key)?.field(name)?.let { it.accepts(values) && !it.isStored(values) } == true }
        }.filterValues { it.isNotEmpty() }
        replace(current.visit.copy(page = page, drafts = possible))
        mutableState.update { it.copy(isLoading = false, error = null) }
    }

    private fun replace(visit: AdminVisit) = mutableState.update { it.copy(visits = it.visits.dropLast(1) + visit) }

    /** With [inPlace], the way back does not lead to the page that is open now. */
    fun open(link: AdminLink, inPlace: Boolean = false) {
        if (link.isExternal || current.isSending) return
        // An archived season only leads to its own pages.
        val target =
            link.copy(
                isArchive = link.isArchive || (current.visit.link.isArchive && !current.isOverview),
                subject = link.subject ?: current.visit.link.subject.takeIf { inPlace },
            )
        whenDiscarded {
            when (link.risk) {
                Risk.None -> goTo(target, inPlace)

                Risk.Unknown -> ask(
                    AdminQuestion("${link.text}?", "Kicktipp könnte dabei sofort etwas ändern.", subjects(link), "Fortfahren", isDestructive = false) {
                        goTo(target, inPlace)
                    },
                )

                Risk.Destructive -> ask(
                    AdminQuestion(
                        "${link.text}?",
                        "Kicktipp kann das sofort ausführen, und es lässt sich nicht rückgängig machen.",
                        subjects(link),
                        "Fortfahren",
                    ) {
                        goTo(target, inPlace)
                    },
                )
            }
        }
    }

    private fun goTo(link: AdminLink, inPlace: Boolean) {
        val before = if (inPlace && !current.isOverview) current.visits.dropLast(1) else current.visits
        loading?.cancel()
        mutableState.update { it.copy(visits = before + AdminVisit(link), isLoading = false, message = null, fieldErrors = emptyMap(), error = null) }
        refresh()
    }

    /** False if the overview is already open. */
    fun back(): Boolean {
        if (current.isOverview) return false
        if (!current.isSending) {
            whenDiscarded {
                loading?.cancel()
                mutableState.update { it.copy(visits = it.visits.dropLast(1), isLoading = false, message = null, fieldErrors = emptyMap(), error = null) }
                refresh()
            }
        }
        return true
    }

    /** Asks before [proceed] leads away from changes that were not sent. Returns false if there are none. */
    fun leave(proceed: () -> Unit): Boolean {
        if (current.changes == 0) return false
        whenDiscarded(proceed)
        return true
    }

    private fun whenDiscarded(proceed: () -> Unit) {
        val changes = current.changes
        if (changes == 0) return proceed()
        val count = if (changes == 1) "Eine Änderung ist" else "$changes Änderungen sind"
        ask(
            AdminQuestion("Änderungen verwerfen?", "$count noch nicht gespeichert.", confirm = "Verwerfen") {
                replace(current.visit.copy(drafts = emptyMap()))
                proceed()
            },
        )
    }

    private fun ask(question: AdminQuestion) = mutableState.update { it.copy(question = question) }

    fun answer(isConfirmed: Boolean) {
        val question = current.question ?: return
        mutableState.update { it.copy(question = null) }
        if (isConfirmed) question.onConfirm()
    }

    fun dismissMessage() = mutableState.update { it.copy(message = null) }

    fun edit(form: AdminBlock.Form, name: String, values: List<String>) {
        if (current.isSending) return
        val field = form.field(name) ?: return
        val drafts = current.visit.drafts
        val changes = drafts[form.key].orEmpty().let { if (field.isStored(values)) it - name else it + (name to values) }
        replace(current.visit.copy(drafts = if (changes.isEmpty()) drafts - form.key else drafts + (form.key to changes)))
        mutableState.update { it.copy(message = null, fieldErrors = it.fieldErrors - name) }
    }

    /** Sends the changed form, usually the only one of the page. The check mark stays if there is another one. */
    fun save() {
        val form = current.unsaved ?: return
        press(form, form.savingButton)
    }

    /** The address of the open page below the admin area. */
    private fun page() = adminPage(current.visit.page?.path.orEmpty(), community).orEmpty()

    fun press(form: AdminBlock.Form, button: FormButton?) {
        if (current.isSending) return
        val changes = form.effective(current.visit.drafts[form.key].orEmpty())
        val page = page()
        val risk = AdminSafety.riskOfButton(button, form.form.isPost, page, adminPage(form.form.action, community).orEmpty())
        val losses = form.losses(changes)
        val send = { send(form, changes, button) }
        when {
            risk == Risk.Destructive -> ask(
                AdminQuestion(
                    "${button?.text ?: "Absenden"}?",
                    "Das lässt sich nicht rückgängig machen.",
                    (subjects(null) + form.chosen(changes).filterNot { choice -> losses.any { choice in it } } + losses).distinct(),
                    "Fortfahren",
                    onConfirm = send,
                ),
            )

            losses.isNotEmpty() -> ask(AdminQuestion("Wirklich speichern?", "Das lässt sich nicht rückgängig machen.", losses, "Speichern", onConfirm = send))

            risk == Risk.Unknown -> ask(
                AdminQuestion(
                    "${button?.text ?: "Absenden"}?",
                    "Kicktipp führt das sofort aus.",
                    (subjects(null) + form.chosen(changes)).distinct(),
                    "Fortfahren",
                    isDestructive = false,
                    onConfirm = send,
                ),
            )

            else -> send()
        }
    }

    /** What the pages on the way to this one were about. The group itself always counts. */
    private fun subjects(link: AdminLink?): List<String> = listOf(
        (listOfNotNull(link) + current.visits.map(AdminVisit::link).reversed()).firstNotNullOfOrNull(AdminLink::subject)?.let { "$it ($groupName)" }
            ?: groupName,
    )

    private fun AdminBlock.Form.losses(changes: Map<String, List<String>>): List<String> {
        val questions = content.filterIsInstance<AdminBlock.Field>().flatMap { listOf(it) + it.followUps }.associateBy(AdminBlock.Field::name)
        return changes.mapNotNull { (name, values) ->
            val question = questions[name]
            val loss = field(name)?.let { AdminSafety.lossBy(it, question?.help.orEmpty(), values) } ?: return@mapNotNull null
            listOfNotNull(question?.note?.ifEmpty { question.label }, loss).joinToString(": ")
        }
    }

    /** What is ticked in a list, such as the members to remove. */
    private fun AdminBlock.Form.chosen(changes: Map<String, List<String>>): List<String> {
        val listed = content.filterIsInstance<AdminBlock.Table>().flatMap { it.rows }.flatMap { it.cells }.flatMap { it.fields }.map { it.name }.toSet()
        return form.fields.filter { it.options.size > 1 || it.name in changes || it.name in listed }.flatMap { field ->
            (changes[field.name] ?: field.values).mapNotNull { value -> field.options.find { it.value == value }?.text?.takeIf(String::isNotEmpty) }
        }
    }

    private fun send(form: AdminBlock.Form, changes: Map<String, List<String>>, button: FormButton?) {
        if (current.isSending) return
        loading?.cancel()
        mutableState.update { it.copy(isSending = true, isLoading = false, message = null, fieldErrors = emptyMap(), error = null) }
        sending = scope.launch {
            try {
                // Saving loads the page before and afterwards.
                val isVerifiable = !current.visit.isAnswer && current.visit.link.risk == Risk.None && !AdminSafety.movesGroup(page())
                if (form.isSaving && form.form.isPost && isVerifiable) {
                    save(form, changes, button)
                } else {
                    submit(form, changes, button)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = describe(e)
                mutableState.update { it.copy(message = AdminMessage(reason, NoticeKind.Error)) }
            } finally {
                mutableState.update { it.copy(isSending = false) }
            }
        }
    }

    /** With a fresh form, so that what somebody else has changed in the meantime stays. */
    private suspend fun save(form: AdminBlock.Form, changes: Map<String, List<String>>, button: FormButton?) {
        val link = current.visit.link
        val fresh = load(link).form(form.key) ?: throw FormChanged()
        // Without a matchday or a season in the address, Kicktipp shows the current one, and that can be another one by now.
        if (fresh.form.subjects != form.form.subjects) throw FormChanged()
        val pressed = if (button == null) null else fresh.form.buttons.find { it.name == button.name && it.text == button.text } ?: throw FormChanged()
        val (answer, stored) = try {
            afterSending { repository.send(fresh.form, changes, pressed, link.isArchive) } to afterSending { load(link) }
        } catch (e: LeftAdminArea) {
            throw UncertainResult(describe(e))
        }
        val rejection = answer.form(form.key)?.errors.orEmpty()
        val storedForm = stored.form(form.key)
        // For example "Allen Spielen zuordnen", which Kicktipp no longer offers once it is done.
        val gone = if (storedForm == null) emptySet() else changes.keys.filter { storedForm.field(it) == null }.toSet()
        val missing = (changes - gone).filter { (name, values) -> storedForm?.field(name)?.let { it.isEnabled && !it.hasTaken(values) } ?: true }
        fun said(kind: NoticeKind) = answer.notices.filter { it.kind == kind }.joinToString("\n", transform = AdminBlock.Notice::text)
        show(stored, current.visit.drafts.mapValues { (key, drafts) -> if (key == form.key) drafts.filterKeys(missing::containsKey) else drafts })
        val message = when {
            missing.isNotEmpty() || answer.hasErrors -> {
                val labels = form.labels(missing.keys).joinToString().ifEmpty { "die Änderungen" }
                AdminMessage(said(NoticeKind.Error).ifEmpty { "Kicktipp hat nicht übernommen: $labels" }, NoticeKind.Error)
            }

            gone.isNotEmpty() -> {
                val labels = form.labels(gone).joinToString().ifEmpty { "den Änderungen" }
                AdminMessage("Abgeschickt. Kicktipp fragt nicht mehr nach: $labels. Prüfe, ob alles stimmt.", NoticeKind.Info)
            }

            else -> AdminMessage(said(NoticeKind.Success).ifEmpty { "Gespeichert." }, NoticeKind.Success)
        }
        mutableState.update { it.copy(message = message, fieldErrors = rejection) }
    }

    private fun AdminBlock.Form.labels(names: Set<String>): List<String> =
        content.filterIsInstance<AdminBlock.Field>().flatMap { listOf(it) + it.followUps }.filter { it.name in names }.map(AdminBlock.Field::label)

    /** Shows what Kicktipp answers, because only that tells whether something was created or deleted. */
    private suspend fun submit(form: AdminBlock.Form, changes: Map<String, List<String>>, button: FormButton?) {
        val visit = current.visit
        val answer = try {
            afterSending { repository.send(form.form, changes, button, visit.link.isArchive) }
        } catch (e: LeftAdminArea) {
            // For example after the group was deleted. The overview then tells what is left.
            mutableState.update { it.copy(visits = it.visits.take(1).map { first -> first.copy(page = null) }, isSending = false) }
            refresh()
            val message = when {
                e.isDeleted -> "Die Runde ist gelöscht. Auf kicktipp.de kannst du sie noch zwei Wochen lang wiederherstellen."
                e.isOtherGroup -> "Abgeschickt. Die Runde hat jetzt eine neue Adresse. Wähle sie neu aus."
                else -> "Abgeschickt. Kicktipp hat danach den Bereich verlassen."
            }
            mutableState.update { it.copy(message = AdminMessage(message, NoticeKind.Info)) }
            return
        }
        val isSamePage = answer.path.substringBefore('?') == visit.page?.path?.substringBefore('?')
        val isRejected = answer.hasErrors
        val known = current.visits.indexOfLast { it.link.target.substringBefore('?') == answer.path.substringBefore('?') }
        // Whatever Kicktipp shows right after a form, at the address of that form, only exists as its answer.
        val isAnswer = form.form.isPost && answer.path == form.form.action
        val said = answer.notices.filter { it.kind != NoticeKind.Info }
        // Without a word about it, Kicktipp usually shows a form again because something is wrong.
        val isBack = isAnswer && answer.form(form.key) != null && said.isEmpty()
        mutableState.update { state ->
            val kept = if (isSamePage || known < 0) state.visits.dropLast(1) else state.visits.take(known)
            val before = if (isSamePage) visit.link else state.visits.getOrNull(known)?.link
            val link = when {
                before != null && (before.target == answer.path || (isSamePage && isAnswer)) -> before

                // It can be about another season or matchday than before, which then has to be the one that is loaded and saved.
                else -> (before ?: AdminLink(answer.title, answer.path, subject = visit.link.subject)).copy(
                    target = answer.path,
                    risk = AdminSafety.riskOfLink(answer.title, adminPage(answer.path, community).orEmpty()),
                    isArchive = visit.link.isArchive || before?.isArchive == true,
                )
            }
            state.copy(visits = kept + AdminVisit(link, isAnswer = isAnswer, isRequested = true))
        }
        // After a mistake, everything that was typed stays, and what was typed in another form of the same page always does.
        val others = if (isAnswer || answer.path == visit.page?.path) visit.drafts - form.key else emptyMap()
        show(answer, others + if (isRejected || isBack) visit.drafts.filterKeys { it == form.key } else emptyMap())
        val message = when {
            isRejected -> AdminMessage(
                said.joinToString("\n") { it.text }.ifEmpty { "Kicktipp hat das nicht angenommen. Prüfe deine Eingaben." },
                NoticeKind.Error,
            )

            said.isNotEmpty() -> AdminMessage(said.joinToString("\n") { it.text }, NoticeKind.Success)

            !form.form.isPost || (button != null && !AdminSafety.isSaving(button) && AdminSafety.riskOfButton(button, true, "", "") == Risk.None) -> null

            isSamePage && answer.form(form.key) != null -> AdminMessage("Kicktipp zeigt das Formular noch einmal. Prüfe, ob alles stimmt.", NoticeKind.Info)

            else -> AdminMessage("Abgeschickt. Das ist jetzt der Stand bei Kicktipp.", NoticeKind.Info)
        }
        mutableState.update { it.copy(message = message, fieldErrors = answer.forms.fold(emptyMap()) { all, next -> all + next.errors }) }
    }

    /** From here on, a missing answer does not mean that nothing has happened. */
    private suspend fun <T> afterSending(request: suspend () -> T): T = try {
        request()
    } catch (e: CancellationException) {
        throw e
    } catch (e: LeftAdminArea) {
        throw e
    } catch (e: FormChanged) {
        throw e
    } catch (e: FormElsewhere) {
        throw e
    } catch (e: KicktippException.NotLoggedIn) {
        throw e
    } catch (e: Exception) {
        throw UncertainResult(describe(e))
    }

    private class UncertainResult(reason: String) :
        Exception("$reason Ob die Änderung angekommen ist, ist unklar. Lade die Seite neu, deine Eingaben bleiben stehen.")

    private fun describe(error: Exception): String {
        if (error is KicktippException.NotLoggedIn) mutableState.update { it.copy(isSessionExpired = true) }
        return when (error) {
            is KicktippException, is LeftAdminArea, is FormChanged, is FormElsewhere, is UncertainResult -> error.message.orEmpty()
            else -> "Keine Verbindung zu Kicktipp."
        }
    }

    /** After the user was asked to sign in again. */
    fun sessionHandled() = mutableState.update { it.copy(isSessionExpired = false) }
}

private fun FormField.accepts(values: List<String>) = options.isEmpty() || options.map { it.value }.containsAll(values)

/** The order of ticks does not matter. */
private fun FormField.isStored(values: List<String>): Boolean = this.values.sorted() == values.sorted()

private val date = Regex("\\d{1,2}\\.\\d{1,2}\\.\\d{4}( \\d{1,2}:\\d{2})?")
private val leadingZeros = Regex("\\b0+(?=\\d)")

/** Kicktipp may write a number or a date in another way or cut off spaces. */
private fun FormField.hasTaken(values: List<String>): Boolean {
    fun normal(all: List<String>) = all.map { value ->
        value.trim().replace("\r\n", "\n").let { if (date.matches(it)) it.replace(leadingZeros, "") else it.toIntOrNull()?.toString() ?: it }
    }.sorted()
    return normal(this.values) == normal(values)
}

/** Which season, matchday, rule or member a form is about. */
private val PageForm.subjects: List<Pair<String, String>>
    get() = hidden.filter { (name, _) -> name.endsWith("Id", ignoreCase = true) || name.endsWith("Index", ignoreCase = true) }

/** Keeps the open page and its changes while the user looks at something else. */
internal class AdminViewModel(community: String, groupName: String) : ViewModel() {
    val area = AdminArea(viewModelScope, community, groupName, AdminRepository(community)).also(areas::add)

    override fun onCleared() {
        areas -= area
    }

    companion object {
        private val areas = mutableListOf<AdminArea>()

        /** The view models outlast the session. */
        fun forgetAll() = areas.forEach(AdminArea::forget)
    }
}
