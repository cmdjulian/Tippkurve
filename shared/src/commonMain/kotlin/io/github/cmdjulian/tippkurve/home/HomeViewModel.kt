package io.github.cmdjulian.tippkurve.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.russhwolf.settings.Settings
import io.github.cmdjulian.tippkurve.bonus.BonusDates
import io.github.cmdjulian.tippkurve.bonus.BonusTrend
import io.github.cmdjulian.tippkurve.bonus.bonusTrend
import io.github.cmdjulian.tippkurve.duel.DuelLoader
import io.github.cmdjulian.tippkurve.duel.DuelTips
import io.github.cmdjulian.tippkurve.duel.FormLoader
import io.github.cmdjulian.tippkurve.inbox.Inbox
import io.github.cmdjulian.tippkurve.kicktipp.BonusTip
import io.github.cmdjulian.tippkurve.kicktipp.Community
import io.github.cmdjulian.tippkurve.kicktipp.KicktippException
import io.github.cmdjulian.tippkurve.kicktipp.KicktippRepository
import io.github.cmdjulian.tippkurve.kicktipp.LeagueTable
import io.github.cmdjulian.tippkurve.kicktipp.MatchdayNames
import io.github.cmdjulian.tippkurve.kicktipp.MatchdayOverview
import io.github.cmdjulian.tippkurve.kicktipp.OwnBonusTip
import io.github.cmdjulian.tippkurve.kicktipp.OwnTip
import io.github.cmdjulian.tippkurve.kicktipp.OwnTips
import io.github.cmdjulian.tippkurve.kicktipp.RankedTip
import io.github.cmdjulian.tippkurve.kicktipp.RankingRow
import io.github.cmdjulian.tippkurve.kicktipp.Score
import io.github.cmdjulian.tippkurve.kicktipp.Season
import io.github.cmdjulian.tippkurve.kicktipp.SeasonOverview
import io.github.cmdjulian.tippkurve.kicktipp.upcomingTips
import io.github.cmdjulian.tippkurve.race.OpenLigaDb
import io.github.cmdjulian.tippkurve.race.RaceLoader
import io.github.cmdjulian.tippkurve.reminder.ChatNews
import io.github.cmdjulian.tippkurve.reminder.Reminders
import io.github.cmdjulian.tippkurve.save.AutoSaver
import io.github.cmdjulian.tippkurve.save.OpenSaves
import io.github.cmdjulian.tippkurve.save.SaveStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

/** [name] finds the user in archived seasons, where Kicktipp may use another id. */
internal data class Participant(val id: String, val name: String?)

/** Where a group stands, for choosing between groups. [me] is null until the app knows who the user is there. */
internal data class CommunitySummary(val matchday: String, val players: Int, val leader: RankingRow?, val me: RankingRow?)

/** What the user typed for a match, before it is saved. */
internal data class TipDraft(val home: String, val away: String) {
    /** Null while one of the two is missing. */
    val score: Score? get() = Score(home.toIntOrNull() ?: return null, away.toIntOrNull() ?: return null)
    val isEmpty: Boolean get() = home.isEmpty() && away.isEmpty()
}

/** Where the user stands in the season, whichever matchday is on screen. */
internal data class Standing(val name: String, val position: Int, val totalPoints: Int)

/** Everything about one matchday. [ownTips] is null in archived seasons. */
internal data class MatchdayPage(val overview: MatchdayOverview, val ownTips: OwnTips?)

internal data class HomeState(
    val loading: Boolean = true,
    /** True while a refresh the user asked for is running, unlike [loading], which also covers navigation. */
    val refreshing: Boolean = false,
    val error: String? = null,
    val sessionExpired: Boolean = false,
    val communities: List<Community> = emptyList(),
    /** By slug. Filled one after the other while the user chooses a group. */
    val summaries: Map<String, CommunitySummary> = emptyMap(),
    val community: Community? = null,
    val participant: Participant? = null,
    /** Null is the current season. */
    val season: Season? = null,
    val archivedSeasons: List<Season> = emptyList(),
    val overview: MatchdayOverview? = null,
    val ownTips: OwnTips? = null,
    /** Matchdays that are already loaded, by number, so that they appear at once. */
    val pages: Map<Int, MatchdayPage> = emptyMap(),
    /** The next matchdays, starting with the current one. Null while they are still loading. */
    val upcoming: List<OwnTips>? = null,
    val upcomingFailed: Boolean = false,
    /** Null while the bonus questions are still loading. */
    val bonus: List<BonusTip>? = null,
    val bonusFailed: Boolean = false,
    /** Only used for bonus trends, so it stays null if it is not available. */
    val leagueTable: LeagueTable? = null,
    /** Null while the points of all matchdays are still loading. */
    val seasonOverview: SeasonOverview? = null,
    val seasonFailed: Boolean = false,
    /** After which matchday decided bonus questions brought their points, by question id. Unknown ones are missing. */
    val bonusMatchdays: Map<String, Int> = emptyMap(),
    /** By match id, for all matchdays. Only contains what differs from the stored tips. */
    val drafts: Map<String, TipDraft> = emptyMap(),
    /** By question, then by the field of the answer. Null is an answer that was removed. */
    val bonusDrafts: Map<String, Map<String, String?>> = emptyMap(),
    /** By match id or question. */
    val saveStatus: Map<String, SaveStatus> = emptyMap(),
) {
    val me: RankingRow? get() = overview?.ranking?.find { isMe(it.participantId, it.name) }
    val standing: Standing?
        get() = seasonOverview?.players?.find { isMe(it.participantId, it.name) }?.let { Standing(it.name, it.position, it.totalPoints) }
            ?: me?.let { Standing(it.name, it.position, it.totalPoints) }

    /** True if Kicktipp's pages did not tell who the user is. In archived seasons they never do. */
    val isNameUnknown: Boolean
        get() = season == null && !loading && ownTips != null && me == null && overview?.ranking?.isNotEmpty() == true

    /** How many matches of a matchday that has not started everybody has tipped, by participant. Null afterwards. */
    val placedTips: Map<String, Int>?
        get() {
            val current = overview?.takeIf { season == null && it.matches.isNotEmpty() } ?: return null
            if (current.matches.any { it.score != null || it.finished }) return null
            return current.ranking.associate { row ->
                // The user's own tips can be newer than the overview.
                val isOwn = ownTips?.matchday == current.matchday && isMe(row.participantId, row.name)
                row.participantId to if (isOwn) tips.count { it.tip != null } else row.tips.count(RankedTip::placed)
            }
        }
    val missingTips: MissingTips? get() = nextMissingTips(upcoming.orEmpty())

    /** The matchday that can be tipped next, or is being played. Null in archived seasons. */
    val nextMatchday: Int?
        get() = upcoming?.takeIf { season == null }?.let { days ->
            (days.find { day -> day.tips.any(OwnTip::editable) } ?: days.firstOrNull())?.matchday
        }
    val matchdayNames: MatchdayNames get() = MatchdayNames(overview?.matchdayNames.orEmpty())
    val isAdmin: Boolean get() = ownTips?.isAdmin == true
    val openBonusTips: Int? get() = bonus?.count { it.isOpen }

    /** By question id, only for questions the current league table can answer. */
    val bonusTrends: Map<String, BonusTrend>
        get() = bonus.orEmpty().mapNotNull { it.question }.mapNotNull { question ->
            bonusTrend(question, leagueTable, overview?.teamCodes.orEmpty())?.let { question.id to it }
        }.toMap()

    /** There is no tip form for archived seasons, so the tips come from the user's row in the ranking. */
    val tips: List<OwnTip>
        get() = if (season == null) {
            ownTips?.tips.orEmpty()
        } else {
            overview?.matches.orEmpty().mapIndexed { index, match ->
                OwnTip(match.kickoff, match.home, match.away, me?.tips?.getOrNull(index)?.tip, editable = false)
            }
        }
}

/** This state with another matchday open, or null if that one is not loaded yet. */
internal fun HomeState.on(matchday: Int): HomeState? =
    if (overview?.matchday == matchday) this else pages[matchday]?.let { copy(overview = it.overview, ownTips = it.ownTips) }

internal fun HomeState.isMe(participantId: String, name: String): Boolean {
    val me = participant ?: return false
    return participantId == me.id || (season != null && name == me.name)
}

internal class HomeViewModel(private val repository: KicktippRepository, private val settings: Settings) : ViewModel() {
    private val mutableState = MutableStateFlow(HomeState())
    val state: StateFlow<HomeState> = mutableState.asStateFlow()

    private val openLigaDb = OpenLigaDb()
    val raceLoader = RaceLoader(repository, openLigaDb)
    val duelLoader = DuelLoader(settings, openLigaDb)
    val formLoader = FormLoader(openLigaDb, duelLoader)
    val duelTips = DuelTips(repository, settings)
    private val bonusDates = BonusDates(settings)
    val reminders = Reminders(settings, repository)
    val chatNews = ChatNews(settings, repository)
    val inbox = Inbox(settings, repository, reminders.log)

    private data class TipGroup(val community: Community, val matchday: Int)

    private val tipSaver = AutoSaver<TipGroup, String, Score?>(viewModelScope, ::saveTips, ::describe) { group, id, status ->
        showStatus(group.community, id, status)
    }
    private val bonusSaver = AutoSaver<Community, String, Map<String, String?>>(viewModelScope, ::saveBonusTips, ::describe, ::showStatus)
    private val finishSaves: suspend () -> Unit = { finishSaving() }

    private var matchdayJob: Job? = null
    private var neighboursJob: Job? = null
    private val backgroundJobs = mutableListOf<Job>()

    init {
        OpenSaves.finishAll = finishSaves
        loadCommunities()
        viewModelScope.launch {
            state.distinctUntilChanged { old, new -> old.upcoming == new.upcoming && old.bonus == new.bonus }.collect {
                // In archived seasons nothing is upcoming.
                reminders.update(it.community ?: return@collect, it.upcoming ?: return@collect, it.bonus ?: return@collect)
            }
        }
    }

    override fun onCleared() {
        if (OpenSaves.finishAll === finishSaves) OpenSaves.finishAll = null
    }

    fun refresh() {
        val current = state.value
        if (current.refreshing) return
        mutableState.update { it.copy(refreshing = true) }
        if (current.community == null) {
            loadCommunities()
        } else {
            load(current.community, current.season, current.overview?.matchday)
        }
        val jobs = listOfNotNull(matchdayJob) + backgroundJobs
        viewModelScope.launch {
            // Kicktipp often answers so quickly that the indicator would only flash.
            delay(MIN_REFRESH_MILLIS)
            jobs.joinAll()
            mutableState.update { it.copy(refreshing = false) }
        }
    }

    fun selectCommunity(community: Community?) {
        cancelJobs()
        mutableState.update { HomeState(loading = community != null, communities = it.communities, summaries = it.summaries) }
        if (community == null) {
            settings.remove(COMMUNITY_KEY)
            loadSummaries(state.value.communities)
            return
        }
        settings.putString(COMMUNITY_KEY, community.slug)
        val participant = settings.getStringOrNull(participantKey(community))
            ?.let { Participant(it, settings.getStringOrNull(participantNameKey(community))) }
        mutableState.update { it.copy(community = community, participant = participant) }
        load(community, season = null, matchday = null)
    }

    /** Opens a group that the user has just become a member of. */
    fun openJoined(community: Community) {
        cancelJobs()
        mutableState.update { HomeState(communities = it.communities, summaries = it.summaries) }
        settings.putString(COMMUNITY_KEY, community.slug)
        loadCommunities(community)
    }

    fun selectSeason(season: Season?) {
        val community = state.value.community ?: return
        cancelJobs()
        mutableState.update {
            HomeState(
                communities = it.communities,
                summaries = it.summaries,
                community = community,
                participant = it.participant,
                season = season,
                archivedSeasons = it.archivedSeasons,
            )
        }
        load(community, season, matchday = null)
    }

    fun selectMatchday(matchday: Int) {
        val current = state.value
        val community = current.community ?: return
        // What is known already is shown right away, and then updated.
        mutableState.update { it.on(matchday) ?: it }
        loadMatchday(community, current.season, matchday)
    }

    /** Another matchday of the season on screen, without opening it. */
    suspend fun overviewOf(matchday: Int): MatchdayOverview {
        val current = state.value
        return repository.overview(checkNotNull(current.community).slug, matchday, current.season)
    }

    /** Saves the tip after a short break, or deletes it if both fields are empty. */
    fun editTip(tip: OwnTip, draft: TipDraft) {
        val id = tip.id ?: return
        val current = state.value
        val community = current.community ?: return
        val matchday = current.ownTips?.matchday ?: return
        val group = TipGroup(community, matchday)
        val isStored = if (tip.tip == null) draft.isEmpty else draft.score == tip.tip
        // While the previous change is on its way, even the old value has to be saved again.
        val isUnchanged = isStored && current.saveStatus[id] != SaveStatus.Saving
        mutableState.update { it.copy(drafts = if (isUnchanged) it.drafts - id else it.drafts + (id to draft)) }
        if (isUnchanged || (draft.score == null && !draft.isEmpty)) tipSaver.cancel(group, id) else tipSaver.change(group, id, draft.score)
    }

    fun editBonusTip(tip: OwnBonusTip, field: String, value: String?) {
        val community = state.value.community ?: return
        val stored = tip.choices.associate { it.field to it.selected }
        val draft = stored + state.value.bonusDrafts[tip.question].orEmpty() + (field to value)
        val isUnchanged = draft == stored && state.value.saveStatus[tip.question] != SaveStatus.Saving
        mutableState.update {
            it.copy(bonusDrafts = if (isUnchanged) it.bonusDrafts - tip.question else it.bonusDrafts + (tip.question to draft))
        }
        if (isUnchanged) bonusSaver.cancel(community, tip.question) else bonusSaver.change(community, tip.question, draft)
    }

    fun saveNow() {
        tipSaver.saveNow()
        bonusSaver.saveNow()
    }

    suspend fun finishSaving() {
        tipSaver.finish()
        bonusSaver.finish()
    }

    private suspend fun saveTips(group: TipGroup, tips: Map<String, Score?>) {
        val saved = repository.saveTips(group.community.slug, group.matchday, tips)
        updateIn(group.community) { state ->
            state.copy(
                ownTips = if (state.ownTips?.matchday == group.matchday) saved else state.ownTips,
                upcoming = state.upcoming?.map { if (it.matchday == group.matchday) saved else it },
                pages = state.pages.mapValues { (matchday, page) -> if (matchday == group.matchday) page.copy(ownTips = saved) else page },
                // The user may have typed something else in the meantime.
                drafts = state.drafts.filterNot { (id, draft) -> id in tips && draft.score == tips[id] && (draft.score != null || draft.isEmpty) },
            )
        }
    }

    private suspend fun saveBonusTips(community: Community, answers: Map<String, Map<String, String?>>) {
        val saved = repository.saveBonusTips(community.slug, answers.values.fold(emptyMap()) { all, some -> all + some })
        updateIn(community) { state ->
            state.copy(
                bonus = state.bonus?.map { tip -> tip.copy(own = saved.find { it.question == tip.own?.question } ?: tip.own) },
                bonusDrafts = state.bonusDrafts.filterNot { (question, draft) -> answers[question] == draft },
            )
        }
    }

    /** Only if the group and its current season are still open. */
    private fun updateIn(community: Community, change: (HomeState) -> HomeState) = mutableState.update {
        if (it.community == community && it.season == null) change(it) else it
    }

    private fun showStatus(community: Community, key: String, status: SaveStatus?) {
        updateIn(community) { it.copy(saveStatus = if (status == null) it.saveStatus - key else it.saveStatus + (key to status)) }
        if (status == SaveStatus.Saved) {
            viewModelScope.launch {
                delay(CONFIRMATION_MILLIS)
                updateIn(community) { if (it.saveStatus[key] == SaveStatus.Saved) it.copy(saveStatus = it.saveStatus - key) else it }
            }
        }
    }

    private fun describe(error: Exception): String {
        if (error is KicktippException.NotLoggedIn) mutableState.update { it.copy(sessionExpired = true) }
        return (error as? KicktippException)?.message ?: "Keine Verbindung zu Kicktipp."
    }

    fun selectParticipant(row: RankingRow) {
        val community = state.value.community ?: return
        val participant = Participant(row.participantId, row.name)
        save(community, participant)
        mutableState.update { it.copy(participant = participant) }
    }

    private fun save(community: Community, participant: Participant) {
        settings.putString(participantKey(community), participant.id)
        participant.name?.let { settings.putString(participantNameKey(community), it) }
    }

    private fun cancelJobs() {
        matchdayJob?.cancel()
        neighboursJob?.cancel()
        backgroundJobs.forEach(Job::cancel)
        backgroundJobs.clear()
    }

    private fun load(community: Community, season: Season?, matchday: Int?) {
        cancelJobs()
        mutableState.update { it.copy(pages = emptyMap(), upcomingFailed = false, bonusFailed = false, seasonFailed = false) }
        loadMatchday(community, season, matchday)
        if (season == null) loadUpcoming(community)
        loadBonus(community, season)
        loadSeason(community, season)
    }

    private fun loadCommunities(joined: Community? = null) {
        // Somebody with a single group only sees the choice after asking for it, and then stays there.
        val opensSingle = state.value.communities.isEmpty()
        mutableState.update { it.copy(loading = true, error = null) }
        matchdayJob = viewModelScope.launch {
            guarded {
                val listed = repository.communities()
                val communities = if (joined == null || listed.any { it.slug == joined.slug }) listed else listed + joined
                val saved = settings.getStringOrNull(COMMUNITY_KEY)
                mutableState.update { it.copy(loading = false, communities = communities) }
                val community = communities.find { it.slug == saved } ?: communities.singleOrNull()?.takeIf { opensSingle }
                if (community != null) selectCommunity(community) else loadSummaries(communities)
            }
        }
    }

    private fun loadSummaries(communities: List<Community>) {
        backgroundJobs.forEach(Job::cancel)
        backgroundJobs.clear()
        loadInBackground({ it }) {
            communities.forEach { community ->
                val overview = try {
                    repository.overview(community.slug, matchday = null, season = null)
                } catch (e: KicktippException.NotLoggedIn) {
                    throw e
                } catch (_: KicktippException) {
                    return@forEach // The group can still be opened, and shows the error itself.
                }
                val myId = settings.getStringOrNull(participantKey(community))
                val summary = CommunitySummary(
                    matchday = overview.label,
                    players = overview.ranking.size,
                    leader = overview.ranking.firstOrNull(),
                    me = overview.ranking.find { it.participantId == myId },
                )
                mutableState.update { it.copy(summaries = it.summaries + (community.slug to summary)) }
            }
        }
    }

    private fun loadMatchday(community: Community, season: Season?, matchday: Int?) {
        matchdayJob?.cancel()
        neighboursJob?.cancel()
        mutableState.update { it.copy(loading = true, error = null) }
        matchdayJob = viewModelScope.launch {
            guarded {
                val page = pageOf(community, season, matchday)
                val (overview, ownTips) = page
                mutableState.update {
                    it.copy(loading = false, overview = overview, ownTips = ownTips, pages = it.pages + (overview.matchday to page))
                }
                loadNeighbours(community, season, overview)
                if (ownTips != null && state.value.me == null) {
                    findOwnRow(overview, ownTips)?.let(::selectParticipant)
                }
                rememberName(community)
            }
        }
    }

    private suspend fun pageOf(community: Community, season: Season?, matchday: Int?): MatchdayPage {
        val overview = repository.overview(community.slug, matchday, season)
        return MatchdayPage(overview, if (season == null) repository.ownTips(community.slug, overview.matchday) else null)
    }

    /** So that the next swipes find their matchday, the nearest ones first. */
    private fun loadNeighbours(community: Community, season: Season?, overview: MatchdayOverview) {
        neighboursJob = viewModelScope.launch {
            (1..NEIGHBOURS).flatMap { listOf(overview.matchday + it, overview.matchday - it) }
                .filter { it in 1..overview.lastMatchday && it !in state.value.pages }
                .forEach { matchday ->
                    try {
                        val page = pageOf(community, season, matchday)
                        mutableState.update { it.copy(pages = it.pages + (matchday to page)) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        return@launch // Opening the matchday tries again, and shows what is wrong.
                    }
                }
        }
    }

    /** Names can change, and early versions of the app only stored the id. */
    private fun rememberName(community: Community) {
        val current = state.value
        val name = current.me?.name ?: return
        if (current.season != null || current.participant?.name == name) return
        val participant = current.participant?.copy(name = name) ?: return
        save(community, participant)
        mutableState.update { it.copy(participant = participant) }
    }

    private fun loadUpcoming(community: Community) = loadInBackground({ it.copy(upcomingFailed = true) }) {
        val upcoming = repository.upcomingTips(community.slug)
        mutableState.update { it.copy(upcoming = upcoming) }
    }

    private fun loadBonus(community: Community, season: Season?) = loadInBackground({ it.copy(bonusFailed = true) }) {
        val bonus = repository.bonusTips(community.slug, season)
        mutableState.update { it.copy(bonus = bonus) }
        dateBonus(community, season)
        if (season == null && bonus.any { it.question?.results?.isEmpty() == true }) {
            try {
                val table = repository.leagueTable(community.slug)
                mutableState.update { it.copy(leagueTable = table) }
            } catch (_: KicktippException) {
                // Not every group has these pages, and the bonus tab works without a trend.
            }
        }
    }

    /** Needs the bonus questions and the season, whichever comes last. */
    private suspend fun dateBonus(community: Community, season: Season?) {
        val current = state.value
        val scored = current.seasonOverview?.players?.flatMap { it.pointsByMatchday.keys }?.maxOrNull() ?: return
        val questions = current.bonus?.mapNotNull(BonusTip::question) ?: return
        val last = current.overview?.lastMatchday ?: scored
        val matchdays = bonusDates.matchdays(community.slug, questions, scored.takeIf { season == null }, last)
        mutableState.update { it.copy(bonusMatchdays = matchdays) }
    }

    private fun loadSeason(community: Community, season: Season?) = loadInBackground({ it.copy(seasonFailed = true) }) {
        val overview = repository.seasonOverview(community.slug, season)
        mutableState.update { it.copy(seasonOverview = overview) }
        dateBonus(community, season)
        val archiveId = overview.latestArchivedSeasonId
        if (season == null && archiveId != null && state.value.archivedSeasons.isEmpty()) {
            val seasons = repository.archivedSeasons(community.slug, archiveId)
            mutableState.update { it.copy(archivedSeasons = seasons) }
        }
    }

    /** For data that only one tab needs, so a failure must not hide the other tabs. */
    private fun loadInBackground(onFailure: (HomeState) -> HomeState, block: suspend () -> Unit) {
        backgroundJobs += viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: KicktippException.NotLoggedIn) {
                mutableState.update { it.copy(sessionExpired = true) }
            } catch (_: Exception) {
                mutableState.update(onFailure)
            }
        }
    }

    private suspend fun guarded(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: KicktippException.NotLoggedIn) {
            mutableState.update { it.copy(loading = false, sessionExpired = true) }
        } catch (e: KicktippException) {
            mutableState.update { it.copy(loading = false, error = e.message) }
        } catch (_: Exception) {
            mutableState.update { it.copy(loading = false, error = "Keine Verbindung zu Kicktipp.") }
        }
    }

    private fun participantKey(community: Community) = "participant.${community.slug}"

    private fun participantNameKey(community: Community) = "participantName.${community.slug}"

    private companion object {
        const val CONFIRMATION_MILLIS = 3000L
        const val MIN_REFRESH_MILLIS = 700L
        const val COMMUNITY_KEY = "community"
        const val NEIGHBOURS = 2
    }
}
