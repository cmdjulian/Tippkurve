package io.github.cmdjulian.tippkurve.league

import androidx.lifecycle.viewModelScope
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Unlike the unconfined ones, it can also be asked to dispatch, which happens if work ends on another thread. */
private object InPlace : CoroutineDispatcher() {
    override fun dispatch(context: CoroutineContext, block: Runnable) = block.run()
}

@OptIn(ExperimentalCoroutinesApi::class)
class LeagueViewModelTest {
    private val third = "/runde/tippspielplan?tippsaisonId=5&spieltagIndex=3"
    private val pages = FakePages(
        "/runde/tippspielplan" to matchdayPage(2, isFinished = true),
        "/runde/tippspielplan?tippsaisonId=5&spieltagIndex=1" to matchdayPage(1, isFinished = true),
        third to matchdayPage(3, isFinished = false),
        "/runde/tabellen" to tablesPage("gesamt", teamTable(teamRow("1.", "Nordstadt", 9))),
        "/runde/tabellen?option=heim&saisonId=1" to tablesPage("heim", teamTable(teamRow("1.", "Südheim", 6))),
        "/runde/spielregeln" to rulesPage,
        "/runde/punkteregelerklaerung/7" to explanationPage,
    )
    private val archive = FakePages(
        "/runde/tippspielplan?tippsaisonId=4" to matchdayPage(2, isFinished = true),
        "/runde/tippspielplan?tippsaisonId=4&spieltagIndex=3" to matchdayPage(3, isFinished = true),
    )
    private val archiveViewModel = LeagueViewModel(LeagueRepository("runde", "4", archive.http))
    private val viewModel = LeagueViewModel(LeagueRepository("runde", null, pages.http))
    private val state get() = viewModel.state.value

    private suspend fun until(condition: (LeagueState) -> Boolean) = viewModel.state.first(condition)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(InPlace)

    @AfterTest
    fun tearDown(): Unit = runTest {
        // Nothing may still run while another test changes the main dispatcher.
        listOf(viewModel, archiveViewModel).forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() }
        Dispatchers.resetMain()
    }

    @Test
    fun startsWithTheCurrentMatchdayAndKeepsWhatIsLoaded(): Unit = runTest {
        viewModel.step(1) // Nothing is known yet.
        viewModel.show(0)
        until { it.day != null }
        assertEquals(2, state.matchday)
        assertEquals(3, state.nextMatchday)
        viewModel.step(1)
        assertEquals("3. Spieltag", state.switcher?.label)
        until { it.day != null }
        viewModel.step(1) // There is no fourth one.
        assertEquals(3, state.matchday)
        val requests = pages.requests.size
        viewModel.selectMatchday(2)
        assertEquals(2, state.day?.matchday)
        assertEquals(requests, pages.requests.size)
        // It may have changed since then, so it is shown and loaded again.
        viewModel.selectMatchday(3)
        assertNotNull(state.day)
        until { pages.requests.size == requests + 1 || it.errors.isNotEmpty() || it.day?.isFinished == false }
        viewModel.show(0)
        assertEquals(3, state.matchday)
    }

    @Test
    fun loadsAgainAfterARefresh(): Unit = runTest {
        viewModel.show(0)
        until { it.day != null }
        pages.pages["/runde/tippspielplan"] = matchdayPage(3, isFinished = false)
        viewModel.show(1)
        until { it.currentMatchday == 3 }
        assertEquals(3, state.matchday)
        assertEquals(3, state.nextMatchday)
        pages.pages.clear()
        viewModel.show(2)
        until { it.errors.isNotEmpty() }
        assertTrue(state.hasContent(LeagueSection.Fixtures))
    }

    @Test
    fun showsErrorsUntilARetry(): Unit = runTest {
        viewModel.show(0)
        until { it.day != null }
        val page = pages.pages.remove(third)
        viewModel.selectMatchday(3)
        until { it.errors.isNotEmpty() }
        assertNull(state.day)
        assertEquals(3, state.switcher?.matchday)
        pages.pages[third] = page.orEmpty()
        viewModel.retry()
        until { it.day != null }
        assertEquals(emptyMap(), state.errors)
        pages.loggedIn = false
        viewModel.select(LeagueSection.Rules)
        until { it.sessionExpired }
        viewModel.leaveExpiredSession()
        assertEquals(false, state.sessionExpired)
        pages.loggedIn = true
        viewModel.show(0)
        until { it.rules != null }
    }

    @Test
    fun switchesBetweenTables(): Unit = runTest {
        viewModel.select(LeagueSection.Table)
        until { it.table != null }
        viewModel.selectTable(state.options.first()) // Already open.
        assertNull(state.tablePath)
        viewModel.selectTable(state.options.last())
        assertEquals(listOf(false, true), state.options.map(TableLink::isOpen))
        until { it.table != null }
        assertEquals("Südheim", state.table?.tables?.single()?.rows?.single()?.team)
        val requests = pages.requests.size
        viewModel.selectTable(state.options.first())
        assertEquals("Nordstadt", state.table?.tables?.single()?.rows?.single()?.team)
        assertEquals(requests, pages.requests.size)
        viewModel.selectTable(state.competitions.last())
        assertEquals(listOf(false, true), state.competitions.map(TableLink::isOpen))
        until { it.errors.isNotEmpty() }
        assertEquals(2, state.competitions.size)
    }

    @Test
    fun explainsRules(): Unit = runTest {
        viewModel.select(LeagueSection.Rules)
        until { it.rules != null }
        assertTrue(state.hasContent(LeagueSection.Rules))
        viewModel.explain(state.rules.orEmpty().last()) // Has no explanation.
        assertNull(state.explanation)
        val rule = state.rules.orEmpty().first()
        viewModel.explain(rule)
        assertEquals(1, until { it.explanation?.sections != null }.explanation?.sections?.size)
        viewModel.closeExplanation()
        assertNull(state.explanation)
        pages.pages.clear()
        viewModel.explain(rule)
        assertNotNull(until { it.explanation?.error != null }.explanation)
    }

    @Test
    fun leavesABrokenMatchdayAfterARefresh(): Unit = runTest {
        viewModel.show(0)
        until { it.day != null }
        pages.pages.remove(third)
        viewModel.selectMatchday(3)
        until { it.errors.isNotEmpty() }
        viewModel.show(1)
        until { it.errors.isNotEmpty() }
        assertEquals(3, state.nextMatchday)
        assertEquals(3, state.switcher?.matchday)
        viewModel.step(-1)
        assertEquals(2, state.day?.matchday)
    }

    @Test
    fun ignoresWhatACancelledLoadReports(): Unit = runTest {
        archiveViewModel.show(0)
        archiveViewModel.state.first { it.day != null }
        archive.closing = HttpStatusCode.ServiceUnavailable
        archive.onClose = { archiveViewModel.selectMatchday(2) } // The user goes back while the archive is being closed.
        archiveViewModel.selectMatchday(3)
        archive.closed.await()
        archiveViewModel.state.first { it.matchday == 2 }
        repeat(20) { withContext(Dispatchers.Default) { delay(10) } }
        assertEquals(emptyMap(), archiveViewModel.state.value.errors)
    }
}
