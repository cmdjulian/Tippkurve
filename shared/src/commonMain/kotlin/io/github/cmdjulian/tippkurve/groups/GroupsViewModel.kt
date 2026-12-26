package io.github.cmdjulian.tippkurve.groups

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.cmdjulian.tippkurve.groups.GroupsParser.nameField
import io.github.cmdjulian.tippkurve.groups.GroupsParser.playerField
import io.github.cmdjulian.tippkurve.kicktipp.Community
import io.github.cmdjulian.tippkurve.kicktipp.KicktippException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val MIN_PLAYER_NAME = 2
private const val UNCLEAR = "Kicktipp hat nicht klar geantwortet. Schau erst in deinen Runden nach, ob es trotzdem geklappt hat."

internal enum class GroupsTab(val title: String) { Join("Beitreten"), Create("Gründen") }

internal data class FindState(
    val text: String = "",
    val searching: Boolean = false,
    /** Why the search led nowhere. */
    val message: String? = null,
    /** Null while they are still loading. */
    val open: OpenGroups? = null,
    val loadingMore: Boolean = false,
    val openError: String? = null,
)

internal data class CreateState(
    /** Null while it is still loading. */
    val page: CreatePage? = null,
    val form: FormState? = null,
    val error: String? = null,
) {
    val competition: Competition?
        get() = page?.competitionField?.let { form?.valueOf(it) }?.let { id -> page.sections.flatMap(CompetitionSection::competitions).find { it.id == id } }
}

/** The group the user is about to join. [form] is null if Kicktipp does not ask anything, or does not let the user in. */
internal data class JoinState(
    val link: GroupLink,
    val name: String?,
    /** Null while it is still loading. */
    val page: JoinPage? = null,
    val form: FormState? = null,
    val error: String? = null,
    /** True after a form was sent, so that what Kicktipp says is an answer. */
    val isAnswer: Boolean = false,
)

internal data class GroupsState(
    val tab: GroupsTab = GroupsTab.Join,
    val find: FindState = FindState(),
    val create: CreateState = CreateState(),
    /** Null while the user is still looking for a group. */
    val join: JoinState? = null,
    /** The group to open now. The user is a member of it. */
    val joined: Community? = null,
    val sessionExpired: Boolean = false,
)

internal class GroupsViewModel(private val repository: GroupsRepository = GroupsRepository()) : ViewModel() {
    private val mutableState = MutableStateFlow(GroupsState())
    val state: StateFlow<GroupsState> = mutableState.asStateFlow()
    private var searchJob: Job? = null
    private var joinJob: Job? = null

    /** Whenever the dialog opens. What was typed before is still there. */
    fun start() {
        if (state.value.find.open == null) loadOpenGroups()
        if (state.value.create.page == null) loadCreatePage()
    }

    /**
     * Whenever the dialog closes. Returns false while Kicktipp has not answered a form, because the user would never see how
     * it ended. What still loads must not open a group later, and a confirmation has to be asked for again.
     */
    fun close(): Boolean {
        val current = state.value
        if (current.create.form?.step == SendStep.Sending || current.join?.form?.step == SendStep.Sending) return false
        searchJob?.cancel()
        updateFind { it.copy(searching = false) }
        cancelCreate()
        if (current.join?.page == null) leaveGroup() else cancelJoin()
        return true
    }

    /** Once the group is open, because nothing typed is needed anymore. */
    fun reset() {
        mutableState.value = GroupsState()
    }

    fun select(tab: GroupsTab) = mutableState.update { it.copy(tab = tab) }

    fun loadOpenGroups() {
        updateFind { it.copy(openError = null) }
        attempt({ message -> updateFind { it.copy(openError = message) } }) {
            val open = repository.openGroups()
            updateFind { it.copy(open = open) }
        }
    }

    fun loadMoreGroups() {
        val open = state.value.find.open ?: return
        val next = open.next ?: return
        if (state.value.find.loadingMore) return
        updateFind { it.copy(loadingMore = true, openError = null) }
        attempt({ message -> updateFind { it.copy(loadingMore = false, openError = message) } }) {
            val more = repository.openGroups(next)
            val new = more.groups.filter { group -> open.groups.none { it.slug == group.slug } }
            // A page without anything new would lead in circles.
            updateFind { it.copy(open = OpenGroups(open.groups + new, more.next.takeIf { new.isNotEmpty() }), loadingMore = false) }
        }
    }

    fun loadCreatePage() {
        updateCreate { it.copy(error = null) }
        attempt({ message -> updateCreate { it.copy(error = message) } }) { show(repository.createPage()) }
    }

    private fun show(page: CreatePage) = updateCreate { it.copy(page = page, form = it.form?.movedTo(page.form) ?: FormState(page.form)) }

    fun editSearch(text: String) = updateFind { it.copy(text = text, message = null) }

    /** Looks for the exact name, or follows a link. */
    fun search() {
        val text = state.value.find.text.trim()
        if (text.isEmpty() || state.value.find.searching) return
        val link = GroupsParser.link(text)
        when {
            link == null -> {
                updateFind { it.copy(searching = true, message = null) }
                searchJob = attempt({ message -> updateFind { it.copy(searching = false, message = message) } }) {
                    val found = repository.find(text)
                    updateFind { it.copy(searching = false, message = if (found == null) "Es gibt keine Runde, die genau so heißt." else null) }
                    // The user may be doing something else in the meantime.
                    val current = state.value
                    if (found != null && current.find.text.trim() == text && current.tab == GroupsTab.Join &&
                        current.join == null
                    ) {
                        openGroup(found, name = null)
                    }
                }
            }

            link.slug.isEmpty() -> updateFind { it.copy(message = "Dieser Link führt zu keiner Runde.") }

            else -> openGroup(link, name = null)
        }
    }

    /** Shows what the group asks from new members. Nothing is sent yet. */
    fun openGroup(link: GroupLink, name: String?) {
        joinJob?.cancel()
        mutableState.update { it.copy(join = JoinState(link, name)) }
        joinJob = attempt({ message -> updateJoin(link) { it.copy(error = message) } }) {
            val member = repository.myGroups().find { it.slug == link.slug }
            if (member != null) {
                mutableState.update { it.copy(joined = member) }
                return@attempt
            }
            val page = repository.joinPage(link)
            updateJoin(link) {
                if (page == null) {
                    it.copy(error = "Unter dieser Adresse gibt es keine Runde.")
                } else {
                    it.copy(name = page.name ?: it.name, page = page, form = page.form?.let { form -> FormState(form, messages = page.messages) })
                }
            }
        }
    }

    fun reloadGroup() {
        state.value.join?.let { openGroup(it.link, it.name) }
    }

    /** Back to the list, unless Kicktipp is about to answer. */
    fun leaveGroup() {
        if (state.value.join?.form?.step == SendStep.Sending) return
        joinJob?.cancel()
        mutableState.update { it.copy(join = null) }
    }

    fun editCreate(field: String, values: List<String>) = updateCreateForm { it.edit(field, values) }

    fun selectCompetition(competition: Competition) {
        val page = state.value.create.page ?: return
        val field = page.competitionField ?: return
        if (page.sections.any { competition in it.competitions }) editCreate(field, listOf(competition.id))
    }

    /** Asks for a confirmation if everything is filled in. */
    fun askToCreate() = updateCreateForm {
        if (it.step == SendStep.Sending) return@updateCreateForm it
        val name = it.form.nameField
        val player = it.form.playerField
        val problems = listOfNotNull(
            name?.takeIf { field -> it.valueOf(field.name).isBlank() }?.let { field -> field.name to "Gib der Runde einen Namen." },
            player?.takeIf { field -> it.valueOf(field.name).trim().length in 1 until MIN_PLAYER_NAME }?.let { field ->
                field.name to "Der Name muss mindestens $MIN_PLAYER_NAME Zeichen lang sein."
            },
        ).toMap()
        if (problems.isEmpty()) it.copy(step = SendStep.Confirming, failure = null) else it.copy(messages = PageMessages(byField = problems))
    }

    fun cancelCreate() = updateCreateForm { it.unlessSending { copy(step = SendStep.Editing) } }

    fun create() {
        val form = state.value.create.form?.takeIf { it.step == SendStep.Confirming } ?: return
        updateCreateForm { it.copy(step = SendStep.Sending, messages = PageMessages(), failure = null) }
        attempt({ message -> updateCreateForm { it.copy(step = SendStep.Editing, failure = message) } }) {
            val answer = repository.create(form.form, form.values)
            if (answer is GroupsAnswer.NotJoined) answer.page?.let(::show)
            // Neither the group nor the form with a reason: trying again could create it twice.
            val isUnclear = answer is GroupsAnswer.NotJoined && answer.page == null && !answer.messages.hasErrors
            updateCreateForm { it.after(answer, if (isUnclear) UNCLEAR else "Kicktipp hat die Runde nicht angelegt.") }
            if (answer is GroupsAnswer.Joined) mutableState.update { it.copy(joined = answer.community) }
        }
    }

    fun editJoin(field: String, values: List<String>) = updateJoinForm { it.edit(field, values) }

    fun askToJoin() = updateJoinForm { it.unlessSending { copy(step = SendStep.Confirming, failure = null) } }

    fun cancelJoin() = updateJoinForm { it.unlessSending { copy(step = SendStep.Editing) } }

    fun join() {
        val join = state.value.join ?: return
        val form = join.form?.takeIf { it.step == SendStep.Confirming } ?: return
        updateJoinForm { it.copy(step = SendStep.Sending, messages = PageMessages(), failure = null) }
        joinJob = attempt({ message -> updateJoinForm { it.copy(step = SendStep.Editing, failure = message) } }) {
            val slug = join.page?.slug ?: join.link.slug
            val answer = repository.join(slug, form.form, form.values)
            updateJoin(join.link) { current ->
                val sent = current.form ?: return@updateJoin current
                val page = (answer as? GroupsAnswer.NotJoined)?.let { it.page ?: JoinPage(slug, current.name, "", form = null, it.messages) } ?: current.page
                // Kicktipp may ask something else now. Without another form only its answer is left.
                val next = if (page?.form == null) null else sent.movedTo(page.form)
                current.copy(page = page, isAnswer = answer is GroupsAnswer.NotJoined, form = next?.after(answer, "Du bist noch kein Mitglied dieser Runde."))
            }
            if (answer is GroupsAnswer.Joined) mutableState.update { it.copy(joined = answer.community) }
        }
    }

    private fun FormState.after(answer: GroupsAnswer<*>, rejection: String): FormState = when (answer) {
        is GroupsAnswer.Joined -> this
        is GroupsAnswer.NotJoined -> copy(step = SendStep.Editing, messages = answer.messages, failure = rejection)
        GroupsAnswer.Unclear -> copy(step = SendStep.Editing, failure = UNCLEAR)
    }

    private fun updateFind(change: (FindState) -> FindState) = mutableState.update { it.copy(find = change(it.find)) }

    private fun updateCreate(change: (CreateState) -> CreateState) = mutableState.update { it.copy(create = change(it.create)) }

    private fun updateCreateForm(change: (FormState) -> FormState) = updateCreate { it.copy(form = it.form?.let(change)) }

    /** Only while that group is still the one on screen. */
    private fun updateJoin(link: GroupLink, change: (JoinState) -> JoinState) = mutableState.update {
        if (it.join?.link == link) it.copy(join = change(it.join)) else it
    }

    private fun updateJoinForm(change: (FormState) -> FormState) = mutableState.update { it.copy(join = it.join?.copy(form = it.join.form?.let(change))) }

    private fun attempt(onFailure: (String) -> Unit, block: suspend () -> Unit): Job = viewModelScope.launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: KicktippException) {
            onFailure(e.message ?: "")
            if (e is KicktippException.NotLoggedIn) mutableState.update { it.copy(sessionExpired = true) }
        } catch (_: Exception) {
            onFailure("Keine Verbindung zu Kicktipp.")
        }
    }
}
