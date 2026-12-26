package io.github.cmdjulian.tippkurve.league

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.cmdjulian.tippkurve.kicktipp.KicktippException
import io.github.cmdjulian.tippkurve.kicktipp.MatchdayNames
import io.github.cmdjulian.tippkurve.kicktipp.MatchdayOverview
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal enum class LeagueSection(val title: String) { Fixtures("Spielplan"), Table("Tabelle"), Rules("Regeln") }

/** The page behind a rule. Both are null while it loads. */
internal data class RuleExplanation(val rule: RuleSection, val sections: List<RuleSection>? = null, val error: String? = null)

internal data class LeagueState(
    val section: LeagueSection = LeagueSection.Fixtures,
    /** The one on screen. Null until Kicktipp has told which one is the current one. */
    val matchday: Int? = null,
    /** The one that Kicktipp opens by itself. */
    val currentMatchday: Int? = null,
    /** All that are loaded, by number, so that they appear at once. */
    val days: Map<Int, FixtureDay> = emptyMap(),
    /** The [TableLink.path] on screen, or null for what Kicktipp opens by itself. */
    val tablePath: String? = null,
    val tables: Map<String?, LeagueTables> = emptyMap(),
    /** The latest one, whose choices stay on screen while another table loads. */
    val tableChoices: LeagueTables? = null,
    val rules: List<RuleSection>? = null,
    val explanation: RuleExplanation? = null,
    /** What could not be loaded. There may still be something older to show. */
    val errors: Map<LeagueSection, String> = emptyMap(),
    val sessionExpired: Boolean = false,
) {
    val day: FixtureDay? get() = days[matchday]
    val table: LeagueTables? get() = tables[tablePath]

    /** For choosing a matchday, even while the one on screen still loads. */
    val switcher: MatchdayOverview?
        get() = day?.overview ?: days.values.firstOrNull()?.let { known ->
            matchday?.let { known.emptyOverview(it, MatchdayNames(known.overview.matchdayNames).of(it)) }
        }

    /** The matchday that is being played or comes next. */
    val nextMatchday: Int?
        get() = days[currentMatchday]?.let { if (it.isFinished) (it.matchday + 1).takeIf { next -> next <= it.overview.lastMatchday } else it.matchday }

    val competitions: List<TableLink> get() = tableChoices?.competitions.orEmpty().marked()
    val options: List<TableLink> get() = tableChoices?.options.orEmpty().marked()

    /** While another table loads, its link counts as the open one. */
    private fun List<TableLink>.marked() = if (tablePath != null && any { it.path == tablePath }) map { it.copy(isOpen = it.path == tablePath) } else this

    fun hasContent(section: LeagueSection): Boolean = when (section) {
        LeagueSection.Fixtures -> day != null
        LeagueSection.Table -> table != null
        LeagueSection.Rules -> rules != null
    }
}

internal class LeagueViewModel(private val repository: LeagueRepository) : ViewModel() {
    private val mutableState = MutableStateFlow(LeagueState())
    val state: StateFlow<LeagueState> = mutableState.asStateFlow()

    private val jobs = mutableMapOf<LeagueSection, Job>()
    private var explanationJob: Job? = null

    /** Sections whose content is missing or should be loaded again. */
    private val outdated = LeagueSection.entries.toMutableSet()
    private var refreshes: Int? = null

    /** To be called whenever the page appears. It loads everything again if the user has refreshed since the last time. */
    fun show(refreshes: Int) {
        if (this.refreshes != null && this.refreshes != refreshes) {
            outdated += LeagueSection.entries
            mutableState.update {
                // Without the current matchday there would be no way to leave one that cannot be loaded.
                it.copy(
                    days = it.days.filterKeys { day -> day == it.matchday || day == it.currentMatchday },
                    tables = it.tables.filterKeys { path -> path == it.tablePath },
                )
            }
        }
        this.refreshes = refreshes
        loadIfNeeded()
    }

    fun select(section: LeagueSection) {
        mutableState.update { it.copy(section = section) }
        loadIfNeeded()
    }

    /** The view model outlives the login, after which the old session must not count as expired again. */
    fun leaveExpiredSession() = mutableState.update { it.copy(sessionExpired = false, errors = emptyMap(), explanation = null) }

    fun retry() = load(state.value.section)

    private fun loadIfNeeded() {
        val section = state.value.section
        if (section in outdated && jobs[section]?.isActive != true) load(section)
    }

    private fun load(section: LeagueSection) = when (section) {
        LeagueSection.Fixtures -> state.value.let { loadFixtures(it.matchday.takeIf { day -> day != it.currentMatchday }) }
        LeagueSection.Table -> loadTables(state.value.tablePath)
        LeagueSection.Rules -> loadRules()
    }

    fun selectMatchday(matchday: Int) {
        val last = state.value.switcher?.lastMatchday ?: return
        if (matchday !in 1..last || matchday == state.value.matchday) return
        mutableState.update { it.copy(matchday = matchday, errors = it.errors - LeagueSection.Fixtures) }
        // Nothing changes anymore after the last match. Everything else is shown at once and then updated.
        if (state.value.day?.isFinished == true) jobs[LeagueSection.Fixtures]?.cancel() else loadFixtures(matchday)
    }

    fun step(matchdays: Int) {
        state.value.matchday?.let { selectMatchday(it + matchdays) }
    }

    fun selectTable(link: TableLink) {
        if (link.isOpen) return
        mutableState.update { it.copy(tablePath = link.path, errors = it.errors - LeagueSection.Table) }
        val known = state.value.table
        if (known == null) {
            loadTables(link.path)
        } else {
            jobs[LeagueSection.Table]?.cancel()
            mutableState.update { it.copy(tableChoices = known) }
        }
    }

    private fun loadFixtures(matchday: Int?) = launch(LeagueSection.Fixtures) {
        val day = repository.fixtures(matchday, state.value.days.values.firstNotNullOfOrNull(FixtureDay::seasonId))
        mutableState.update {
            it.copy(
                matchday = day.matchday,
                currentMatchday = if (matchday == null) day.matchday else it.currentMatchday,
                days = it.days + (day.matchday to day),
            )
        }
    }

    private fun loadTables(path: String?) = launch(LeagueSection.Table) {
        val tables = repository.tables(path)
        mutableState.update { state ->
            // Also under its own link, so that the way back needs no request.
            val paths = listOf(path) + tables.options.filter(TableLink::isOpen).map(TableLink::path)
            state.copy(tables = state.tables + paths.associateWith { tables }, tableChoices = tables)
        }
    }

    private fun loadRules() = launch(LeagueSection.Rules) {
        val rules = inReadingOrder(repository.rules())
        mutableState.update { it.copy(rules = rules) }
    }

    private fun launch(section: LeagueSection, block: suspend () -> Unit) {
        jobs[section]?.cancel()
        mutableState.update { it.copy(errors = it.errors - section) }
        jobs[section] = viewModelScope.launch {
            try {
                block()
                outdated -= section
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive() // Closing the archive can still fail after a newer load has replaced this one.
                outdated += section
                val message = describe(e)
                mutableState.update { it.copy(errors = it.errors + (section to message)) }
            }
        }
    }

    fun explain(rule: RuleSection) {
        val path = rule.explanationPath ?: return
        explanationJob?.cancel()
        mutableState.update { it.copy(explanation = RuleExplanation(rule)) }
        explanationJob = viewModelScope.launch {
            val explanation = try {
                RuleExplanation(rule, sections = repository.rules(path))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                RuleExplanation(rule, error = describe(e))
            }
            mutableState.update { it.copy(explanation = explanation) }
        }
    }

    fun closeExplanation() {
        explanationJob?.cancel()
        mutableState.update { it.copy(explanation = null) }
    }

    private fun describe(error: Exception): String {
        if (error is KicktippException.NotLoggedIn) mutableState.update { it.copy(sessionExpired = true) }
        return (error as? KicktippException)?.message ?: "Keine Verbindung zu Kicktipp."
    }
}
