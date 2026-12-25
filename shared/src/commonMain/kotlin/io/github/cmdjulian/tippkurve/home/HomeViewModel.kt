package io.github.cmdjulian.tippkurve.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.russhwolf.settings.Settings
import io.github.cmdjulian.tippkurve.bonus.BonusTrend
import io.github.cmdjulian.tippkurve.bonus.bonusTrend
import io.github.cmdjulian.tippkurve.kicktipp.BonusTip
import io.github.cmdjulian.tippkurve.kicktipp.Community
import io.github.cmdjulian.tippkurve.kicktipp.KicktippException
import io.github.cmdjulian.tippkurve.kicktipp.KicktippRepository
import io.github.cmdjulian.tippkurve.kicktipp.LeagueTable
import io.github.cmdjulian.tippkurve.kicktipp.MatchdayOverview
import io.github.cmdjulian.tippkurve.kicktipp.OwnTip
import io.github.cmdjulian.tippkurve.kicktipp.OwnTips
import io.github.cmdjulian.tippkurve.kicktipp.RankingRow
import io.github.cmdjulian.tippkurve.kicktipp.Season
import io.github.cmdjulian.tippkurve.kicktipp.SeasonOverview
import io.github.cmdjulian.tippkurve.race.RaceLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

/** [name] finds the user in archived seasons, where Kicktipp may use another id. */
internal data class Participant(val id: String, val name: String?)

/** Where a group stands, for choosing between groups. [me] is null until the app knows who the user is there. */
internal data class CommunitySummary(
    val matchday: String,
    val players: Int,
    val leader: RankingRow?,
    val me: RankingRow?,
)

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
) {
    val me: RankingRow? get() = overview?.ranking?.find { isMe(it.participantId, it.name) }
    val openTips: Int? get() = upcoming?.sumOf { matchday -> matchday.tips.count { it.isOpen } }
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

internal fun HomeState.isMe(participantId: String, name: String): Boolean {
    val me = participant ?: return false
    return participantId == me.id || (season != null && name == me.name)
}

internal class HomeViewModel(
    private val repository: KicktippRepository,
    private val settings: Settings,
) : ViewModel() {
    private val mutableState = MutableStateFlow(HomeState())
    val state: StateFlow<HomeState> = mutableState.asStateFlow()

    val raceLoader = RaceLoader(repository)

    private var matchdayJob: Job? = null
    private val backgroundJobs = mutableListOf<Job>()

    init {
        loadCommunities()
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
        loadMatchday(current.community ?: return, current.season, matchday)
    }

    fun selectParticipant(row: RankingRow?) {
        val community = state.value.community ?: return
        val participant = row?.let { Participant(it.participantId, it.name) }
        if (participant == null) {
            settings.remove(participantKey(community))
            settings.remove(participantNameKey(community))
        } else {
            save(community, participant)
        }
        mutableState.update { it.copy(participant = participant) }
    }

    private fun save(community: Community, participant: Participant) {
        settings.putString(participantKey(community), participant.id)
        participant.name?.let { settings.putString(participantNameKey(community), it) }
    }

    private fun cancelJobs() {
        matchdayJob?.cancel()
        backgroundJobs.forEach(Job::cancel)
        backgroundJobs.clear()
    }

    private fun load(community: Community, season: Season?, matchday: Int?) {
        cancelJobs()
        mutableState.update { it.copy(upcomingFailed = false, bonusFailed = false, seasonFailed = false) }
        loadMatchday(community, season, matchday)
        if (season == null) loadUpcoming(community)
        loadBonus(community, season)
        loadSeason(community, season)
    }

    private fun loadCommunities() {
        mutableState.update { it.copy(loading = true, error = null) }
        matchdayJob = viewModelScope.launch {
            guarded {
                val communities = repository.communities()
                val saved = settings.getStringOrNull(COMMUNITY_KEY)
                mutableState.update { it.copy(loading = false, communities = communities) }
                val community = communities.find { it.slug == saved } ?: communities.singleOrNull()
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
        mutableState.update { it.copy(loading = true, error = null) }
        matchdayJob = viewModelScope.launch {
            guarded {
                val overview = repository.overview(community.slug, matchday, season)
                val ownTips = if (season == null) repository.ownTips(community.slug, overview.matchday) else null
                mutableState.update { it.copy(loading = false, overview = overview, ownTips = ownTips) }
                if (ownTips != null && state.value.me == null) {
                    findOwnRow(overview, ownTips)?.let(::selectParticipant)
                }
                rememberName(community)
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
        val current = repository.ownTips(community.slug)
        val upcoming = mutableListOf(current)
        for (matchday in current.matchday + 1..current.matchday + UPCOMING_MATCHDAYS) {
            val next = repository.ownTips(community.slug, matchday)
            // Past the end of the season Kicktipp answers with a matchday that is already known.
            if (next.tips.isEmpty() || upcoming.any { it.tips == next.tips }) break
            upcoming += next
        }
        mutableState.update { it.copy(upcoming = upcoming) }
    }

    private fun loadBonus(community: Community, season: Season?) = loadInBackground({ it.copy(bonusFailed = true) }) {
        val bonus = repository.bonusTips(community.slug, season)
        mutableState.update { it.copy(bonus = bonus) }
        if (season == null && bonus.any { it.question?.results?.isEmpty() == true }) {
            try {
                val table = repository.leagueTable(community.slug)
                mutableState.update { it.copy(leagueTable = table) }
            } catch (_: KicktippException) {
                // Not every group has these pages, and the bonus tab works without a trend.
            }
        }
    }

    private fun loadSeason(community: Community, season: Season?) = loadInBackground({ it.copy(seasonFailed = true) }) {
        val overview = repository.seasonOverview(community.slug, season)
        mutableState.update { it.copy(seasonOverview = overview) }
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
        const val MIN_REFRESH_MILLIS = 700L
        const val COMMUNITY_KEY = "community"
        const val UPCOMING_MATCHDAYS = 2
    }
}
