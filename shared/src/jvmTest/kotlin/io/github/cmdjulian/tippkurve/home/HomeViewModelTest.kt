package io.github.cmdjulian.tippkurve.home

import io.github.cmdjulian.tippkurve.kicktipp.BonusChoice
import io.github.cmdjulian.tippkurve.kicktipp.BonusOption
import io.github.cmdjulian.tippkurve.kicktipp.BonusTip
import io.github.cmdjulian.tippkurve.kicktipp.Chat
import io.github.cmdjulian.tippkurve.kicktipp.ChatMessage
import io.github.cmdjulian.tippkurve.kicktipp.Community
import io.github.cmdjulian.tippkurve.kicktipp.KicktippException
import io.github.cmdjulian.tippkurve.kicktipp.KicktippRepository
import io.github.cmdjulian.tippkurve.kicktipp.LeagueTable
import io.github.cmdjulian.tippkurve.kicktipp.MatchResult
import io.github.cmdjulian.tippkurve.kicktipp.MatchdayOverview
import io.github.cmdjulian.tippkurve.kicktipp.OwnBonusTip
import io.github.cmdjulian.tippkurve.kicktipp.OwnTip
import io.github.cmdjulian.tippkurve.kicktipp.OwnTips
import io.github.cmdjulian.tippkurve.kicktipp.RankedTip
import io.github.cmdjulian.tippkurve.kicktipp.RankingRow
import io.github.cmdjulian.tippkurve.kicktipp.Score
import io.github.cmdjulian.tippkurve.kicktipp.Season
import io.github.cmdjulian.tippkurve.kicktipp.SeasonOverview
import io.github.cmdjulian.tippkurve.kicktipp.SeasonPlayer
import io.github.cmdjulian.tippkurve.kicktipp.TipRule
import io.github.cmdjulian.tippkurve.reminder.MapSettings
import io.github.cmdjulian.tippkurve.save.SaveStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val work = Community("arbeit", "Arbeit")
private val friends = Community("freunde", "Freunde")
private val lastYear = Season("7", "2025/26")

/** Kicktipp with two players and five matchdays, of which the third is the current one. */
private class FakeKicktipp(var groups: List<Community>) : KicktippRepository {
    var failure: Exception? = null
    var saveFailure: Exception? = null
    val requests = mutableListOf<String>()
    private val tips = mutableMapOf<Int, Score?>()
    private var champion: String? = null

    private fun request(name: String) {
        requests += name
        failure?.let { throw it }
    }

    override suspend fun communities(): List<Community> {
        request("communities")
        return groups
    }

    private fun form(matchday: Int) = OwnTips(matchday, listOf(OwnTip("08.01.27 20:30", "Köln", "Mainz", tips[matchday], editable = true, id = "m$matchday")))

    override suspend fun ownTips(community: String, matchday: Int?): OwnTips {
        request("ownTips $matchday")
        return form(matchday ?: 3)
    }

    override suspend fun saveTips(community: String, matchday: Int, tips: Map<String, Score?>): OwnTips {
        request("saveTips $matchday $tips")
        saveFailure?.let { throw it }
        this.tips[matchday] = tips.values.single()
        return form(matchday)
    }

    private fun bonusForm() = OwnBonusTip(
        deadline = "08.01.27 20:30",
        question = "Wer wird Meister?",
        answers = listOfNotNull(champion),
        slots = 1,
        editable = true,
        choices = listOf(BonusChoice("f1", listOf(BonusOption("1", "Köln"), BonusOption("2", "Mainz")), champion)),
    )

    override suspend fun saveBonusTips(community: String, answers: Map<String, String?>): List<OwnBonusTip> {
        request("saveBonusTips $answers")
        champion = answers.values.single()
        return listOf(bonusForm())
    }

    override suspend fun overview(community: String, matchday: Int?, season: Season?): MatchdayOverview {
        request("overview $matchday ${season?.id}")
        val day = matchday ?: 3
        val tip = listOf(RankedTip(Score(1, 0), 2))
        return MatchdayOverview(
            matchday = day,
            label = "$day. Spieltag",
            lastMatchday = 5,
            matches = listOf(MatchResult("08.01.27 20:30", "Köln", "Mainz", null, finished = false)),
            ranking = listOf(RankingRow("a", 1, 0, "Anna", 2, 0, 20, tip), RankingRow("b", 2, 0, "Ben", 1, 0, 10, tip)),
            teamCodes = emptyMap(),
        )
    }

    override suspend fun bonusTips(community: String, season: Season?): List<BonusTip> {
        request("bonusTips")
        return listOf(BonusTip(bonusForm(), question = null))
    }

    override suspend fun leagueTable(community: String): LeagueTable? = null

    override suspend fun tipRules(community: String, season: Season?): List<TipRule> = emptyList()

    override suspend fun seasonOverview(community: String, season: Season?): SeasonOverview {
        request("seasonOverview")
        return SeasonOverview(listOf(SeasonPlayer("a", 1, "Anna", mapOf(1 to 10, 2 to 10), 0, 20)), latestArchivedSeasonId = "7")
    }

    override suspend fun archivedSeasons(community: String, latestId: String) = listOf(lastYear)

    override suspend fun chats(community: String): List<Chat> = emptyList()

    override suspend fun chatMessages(community: String, chatId: String): List<ChatMessage> = emptyList()
}

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    private val settings = MapSettings()
    private val kicktipp = FakeKicktipp(listOf(work))
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun replaceMainThread() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun restoreMainThread() = Dispatchers.resetMain()

    private fun test(block: suspend TestScope.() -> Unit) = runTest(dispatcher) { block() }

    private fun TestScope.start() = HomeViewModel(kicktipp, settings).also { advanceUntilIdle() }

    @Test
    fun opensTheOnlyGroupWithEverythingInIt() = test {
        val state = start().state.value
        assertEquals(work, state.community)
        assertFalse(state.loading)
        assertEquals(3, state.overview?.matchday)
        assertEquals(listOf(3, 4, 5), state.upcoming?.map { it.matchday })
        assertEquals(setOf(1, 2, 3, 4, 5), state.pages.keys)
        assertEquals(1, state.openBonusTips)
        assertEquals(listOf(lastYear), state.archivedSeasons)
    }

    @Test
    fun staysInTheChoiceWithASingleGroup() = test {
        val viewModel = start()
        viewModel.selectCommunity(null)
        advanceUntilIdle()
        viewModel.refresh()
        advanceUntilIdle()
        assertNull(viewModel.state.value.community)
        assertEquals(listOf(work), viewModel.state.value.communities)
    }

    @Test
    fun opensAGroupTheUserHasJustJoined() = test {
        val viewModel = start()
        kicktipp.groups = listOf(work, friends)
        viewModel.openJoined(friends)
        advanceUntilIdle()
        assertEquals(friends, viewModel.state.value.community)
        // Also one that the list does not show under its name.
        val cafe = Community("cafe", "Café")
        viewModel.openJoined(cafe)
        advanceUntilIdle()
        assertEquals(cafe, viewModel.state.value.community)
        assertEquals(listOf(work, friends, cafe), viewModel.state.value.communities)
    }

    @Test
    fun letsTheUserChooseBetweenGroupsAndRemembersIt() = test {
        kicktipp.groups = listOf(work, friends)
        val viewModel = start()
        assertNull(viewModel.state.value.community)
        assertEquals(setOf("arbeit", "freunde"), viewModel.state.value.summaries.keys)
        assertEquals("Anna", viewModel.state.value.summaries["freunde"]?.leader?.name)
        viewModel.selectCommunity(friends)
        advanceUntilIdle()
        assertEquals(friends, start().state.value.community)
        viewModel.selectCommunity(null)
        advanceUntilIdle()
        assertNull(start().state.value.community)
    }

    @Test
    fun remembersWhoTheUserIs() = test {
        val viewModel = start()
        viewModel.selectParticipant(assertNotNull(viewModel.state.value.overview).ranking[1])
        assertEquals("Ben", viewModel.state.value.me?.name)
        assertEquals("Ben", start().state.value.me?.name)
    }

    @Test
    fun showsAnotherMatchdayAtOnceAndUpdatesIt() = test {
        val viewModel = start()
        kicktipp.requests.clear()
        viewModel.selectMatchday(4)
        assertEquals(4, viewModel.state.value.overview?.matchday)
        advanceUntilIdle()
        assertTrue("overview 4 null" in kicktipp.requests)
        assertEquals(2, viewModel.overviewOf(2).matchday)
    }

    @Test
    fun opensAnArchivedSeasonWithoutTipForms() = test {
        val viewModel = start()
        kicktipp.requests.clear()
        viewModel.selectSeason(lastYear)
        advanceUntilIdle()
        assertEquals(lastYear, viewModel.state.value.season)
        assertNull(viewModel.state.value.ownTips)
        assertTrue(kicktipp.requests.none { it.startsWith("ownTips") })
        viewModel.selectSeason(null)
        advanceUntilIdle()
        assertNotNull(viewModel.state.value.ownTips)
    }

    @Test
    fun savesATipAndForgetsTheDraft() = test {
        val viewModel = start()
        val tip = viewModel.state.value.tips.single()
        viewModel.editTip(tip, TipDraft("2", ""))
        advanceUntilIdle()
        assertTrue(kicktipp.requests.none { it.startsWith("saveTips") })
        viewModel.editTip(tip, TipDraft("2", "1"))
        assertIs<SaveStatus.Waiting>(viewModel.state.value.saveStatus["m3"])
        viewModel.finishSaving()
        assertEquals(SaveStatus.Saved, viewModel.state.value.saveStatus["m3"])
        advanceUntilIdle()
        val state = viewModel.state.value
        assertEquals(Score(2, 1), state.tips.single().tip)
        assertEquals(Score(2, 1), state.upcoming?.first()?.tips?.single()?.tip)
        assertEquals(emptyMap(), state.drafts)
        assertEquals(emptyMap(), state.saveStatus)
    }

    @Test
    fun keepsTheDraftIfSavingFails() = test {
        val viewModel = start()
        kicktipp.saveFailure = IOException()
        viewModel.editTip(viewModel.state.value.tips.single(), TipDraft("2", "1"))
        advanceUntilIdle()
        assertEquals(SaveStatus.Failed("Keine Verbindung zu Kicktipp."), viewModel.state.value.saveStatus["m3"])
        assertEquals(TipDraft("2", "1"), viewModel.state.value.drafts["m3"])
        kicktipp.saveFailure = null
        viewModel.saveNow()
        advanceUntilIdle()
        assertEquals(Score(2, 1), viewModel.state.value.tips.single().tip)
    }

    @Test
    fun savesABonusAnswer() = test {
        val viewModel = start()
        val tip = assertNotNull(viewModel.state.value.bonus?.single()?.own)
        viewModel.editBonusTip(tip, "f1", "2")
        viewModel.editBonusTip(tip, "f1", null)
        assertEquals(emptyMap(), viewModel.state.value.bonusDrafts)
        viewModel.editBonusTip(tip, "f1", "2")
        advanceUntilIdle()
        assertEquals("2", viewModel.state.value.bonus?.single()?.own?.choices?.single()?.selected)
        assertEquals(listOf("saveBonusTips {f1=2}"), kicktipp.requests.filter { it.startsWith("saveBonus") })
    }

    @Test
    fun saysWhatWentWrongAndRecovers() = test {
        kicktipp.failure = IOException()
        val viewModel = start()
        assertEquals("Keine Verbindung zu Kicktipp.", viewModel.state.value.error)
        kicktipp.failure = null
        viewModel.refresh()
        assertTrue(viewModel.state.value.refreshing)
        advanceUntilIdle()
        assertFalse(viewModel.state.value.refreshing)
        assertNull(viewModel.state.value.error)
        kicktipp.failure = IOException()
        viewModel.refresh()
        advanceUntilIdle()
        val state = viewModel.state.value
        assertTrue(state.upcomingFailed && state.bonusFailed && state.seasonFailed)
        assertEquals(3, state.overview?.matchday)
    }

    @Test
    fun noticesThatTheSessionHasExpired() = test {
        kicktipp.failure = KicktippException.NotLoggedIn()
        assertTrue(start().state.value.sessionExpired)
    }
}
