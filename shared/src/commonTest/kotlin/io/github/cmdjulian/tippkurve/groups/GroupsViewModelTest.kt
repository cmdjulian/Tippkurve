package io.github.cmdjulian.tippkurve.groups

import androidx.lifecycle.viewModelScope
import io.github.cmdjulian.tippkurve.kicktipp.Community
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val joined = Community("neu", "Neue Freunde")

@OptIn(ExperimentalCoroutinesApi::class)
class GroupsViewModelTest {
    private val kicktipp = FakeGroupPages()
    private val viewModel = GroupsViewModel(kicktipp.repository)
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun replaceMainThread() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun restoreMainThread(): Unit = runTest(dispatcher) {
        // Nothing may still run while another test changes the main dispatcher.
        viewModel.viewModelScope.coroutineContext.job.cancelAndJoin()
        Dispatchers.resetMain()
    }

    private fun test(block: suspend TestScope.() -> Unit): Unit = runTest(dispatcher) { block() }

    private suspend fun await(condition: (GroupsState) -> Boolean): GroupsState = viewModel.state.first(condition)

    private suspend fun start() {
        viewModel.start()
        await { it.find.open != null && it.create.form != null }
    }

    private suspend fun openNew(): FormState {
        viewModel.editSearch("https://www.kicktipp.de/neu/")
        viewModel.search()
        return await { it.join?.form != null }.join!!.form!!
    }

    @Test
    fun createsAGroupOnlyAfterAConfirmation() = test {
        start()
        viewModel.select(GroupsTab.Create)
        viewModel.askToCreate()
        assertEquals(setOf("name"), viewModel.state.value.create.form?.messages?.byField?.keys)
        viewModel.editCreate("name", listOf("Neue Freunde"))
        viewModel.editCreate("tippername", listOf("A"))
        viewModel.askToCreate()
        assertEquals(setOf("tippername"), viewModel.state.value.create.form?.messages?.byField?.keys)
        viewModel.editCreate("tippername", listOf("Anna"))
        viewModel.selectCompetition(Competition("99", "Nicht im Angebot"))
        assertEquals("11", viewModel.state.value.create.competition?.id)
        viewModel.selectCompetition(Competition("22", "Pokal 26/27"))
        viewModel.create() // Not confirmed yet.
        viewModel.askToCreate()
        viewModel.cancelCreate()
        viewModel.create()
        assertEquals(SendStep.Editing, viewModel.state.value.create.form?.step)

        kicktipp.onPost = { _, _ ->
            kicktipp.groups["neu"] = "Neue Freunde"
            "->/neu/"
        }
        viewModel.askToCreate()
        viewModel.create()
        viewModel.editCreate("name", listOf("Zu spät"))
        viewModel.create()
        assertEquals(joined, await { it.joined != null }.joined)
        assertEquals(listOf("Neue Freunde" to "22"), kicktipp.sent.map { it["name"] to it["wettbewerbangebotForm.saisonId"] })
        viewModel.reset()
        assertEquals(GroupsState(), viewModel.state.value)
    }

    @Test
    fun keepsWhatWasTypedWhenKicktippRefuses() = test {
        start()
        viewModel.editCreate("name", listOf("Neue Freunde"))
        for (answer in listOf<() -> String>(
            { createHtml("Schon vergeben") },
            { error("connection lost") },
            { error("offline".also { kicktipp.isOffline = true }) },
        )) {
            kicktipp.onPost = { _, _ -> answer() }
            viewModel.askToCreate()
            viewModel.create()
            val form = await { it.create.form?.step == SendStep.Editing }.create.form
            assertNotNull(form?.failure)
            assertEquals("Neue Freunde", form.valueOf("name"))
            assertNull(viewModel.state.value.joined)
        }
        assertTrue("Schau erst in deinen Runden" in viewModel.state.value.create.form?.failure.orEmpty())
    }

    @Test
    fun joinsAGroupFromALink() = test {
        start()
        openNew()
        assertEquals("Neue Freunde", viewModel.state.value.join?.name)
        viewModel.editJoin("kennwort", listOf("falsch"))
        kicktipp.onPost = { _, fields ->
            if (fields["kennwort"] == "tor") kicktipp.groups["neu"] = "Neue Freunde"
            content("""<div class="messagebox errors">Kennwort falsch</div>$JOIN_FORM""", "Neue Freunde").takeIf { "neu" !in kicktipp.groups } ?: "->/neu/"
        }
        viewModel.join()
        viewModel.askToJoin()
        viewModel.cancelJoin()
        viewModel.askToJoin()
        viewModel.join()
        viewModel.leaveGroup() // Not while Kicktipp is answering.
        val rejected = await { it.join?.form?.step == SendStep.Editing }.join!!.form!!
        assertEquals(listOf("Kennwort falsch"), rejected.messages.errors)
        assertEquals("falsch", rejected.valueOf("kennwort"))
        viewModel.editJoin("kennwort", listOf("tor"))
        viewModel.askToJoin()
        viewModel.join()
        assertEquals(joined, await { it.joined != null }.joined)
    }

    @Test
    fun saysSoIfTheMembershipIsNotThereYet() = test {
        start()
        openNew()
        kicktipp.onPost = { _, _ -> content("""<div class="messagebox notice">Antrag gestellt</div>""") }
        viewModel.askToJoin()
        viewModel.join()
        val join = await { it.join?.isAnswer == true }.join!!
        assertNull(join.form)
        assertEquals(listOf("Antrag gestellt"), join.page?.messages?.notices)
        viewModel.leaveGroup()
        assertNull(viewModel.state.value.join)
    }

    @Test
    fun opensAGroupTheUserIsAlreadyIn() = test {
        viewModel.openGroup(GroupLink("alt"), name = null)
        assertEquals("alt", await { it.joined != null }.joined?.slug)
    }

    @Test
    fun searchesByName() = test {
        kicktipp.onPost = { _, fields -> if (fields["name"] == "Neue Freunde") "->/neu/" else SEARCH_HTML }
        viewModel.search() // Nothing to search for.
        viewModel.editSearch("kicktipp.de/info/")
        viewModel.search()
        assertNotNull(viewModel.state.value.find.message)
        viewModel.editSearch("Unbekannt")
        viewModel.search()
        assertNotNull(await { it.find.message != null }.find.message)
        viewModel.editSearch(" Neue Freunde ")
        viewModel.search()
        assertEquals("neu", await { it.join?.page != null }.join?.page?.slug)
    }

    @Test
    fun closesOnlyWhenNothingIsOnItsWay() = test {
        start()
        viewModel.editCreate("name", listOf("Neue Freunde"))
        viewModel.askToCreate()
        assertTrue(viewModel.close())
        viewModel.create() // The confirmation is gone.
        assertEquals(emptyList(), kicktipp.sent)
        kicktipp.onPost = { _, _ -> createHtml("Schon vergeben") }
        viewModel.askToCreate()
        viewModel.create()
        assertFalse(viewModel.close())
        await { it.create.form?.step == SendStep.Editing }
        assertTrue(viewModel.close())

        // What still loads must not open a group once the dialog is closed.
        viewModel.openGroup(GroupLink("alt"), name = null)
        assertTrue(viewModel.close())
        assertNull(viewModel.state.value.join)
        viewModel.editSearch("Neue Freunde")
        viewModel.search()
        assertTrue(viewModel.close())
        assertFalse(viewModel.state.value.find.searching)
        advanceUntilIdle()
        assertNull(viewModel.state.value.joined)

        openNew()
        viewModel.askToJoin()
        assertTrue(viewModel.close())
        assertEquals(SendStep.Editing, viewModel.state.value.join?.form?.step)
    }

    @Test
    fun aGroupThatIsNotListedYetWasNotRefused() = test {
        start()
        viewModel.editCreate("name", listOf("Neue Freunde"))
        kicktipp.onPost = { _, _ -> "->/neu/" }
        viewModel.askToCreate()
        viewModel.create()
        val form = await { it.create.form?.step == SendStep.Editing }.create.form
        assertTrue("Schau erst in deinen Runden" in form?.failure.orEmpty())
        assertEquals("Neue Freunde", form?.valueOf("name"))
    }

    @Test
    fun loadsMoreOpenGroupsAndTriesAgain() = test {
        kicktipp.isOffline = true
        viewModel.start()
        val failed = await { it.find.openError != null && it.create.error != null }
        assertNull(failed.find.open)
        kicktipp.isOffline = false
        start()
        kicktipp.isOffline = true
        viewModel.loadMoreGroups()
        await { it.find.openError != null && !it.find.loadingMore }
        kicktipp.isOffline = false
        viewModel.loadMoreGroups()
        val open = await { it.find.open?.groups?.size == 3 }.find.open
        assertEquals(listOf("eins", "zwei", "drei"), open?.groups?.map { it.slug })
        assertNull(open?.next)

        viewModel.openGroup(GroupLink("fehlt"), "Fehlt")
        assertNotNull(await { it.join?.error != null }.join?.error)
        kicktipp.pages["/fehlt/mitgliedwerden"] = content(JOIN_FORM)
        viewModel.reloadGroup()
        assertNotNull(await { it.join?.form != null }.join)
    }

    @Test
    fun noticesAnExpiredSession() = test {
        kicktipp.pages["/info/tippspiel/offen/"] = "->/info/profil/login"
        viewModel.start()
        assertTrue(await { it.sessionExpired }.sessionExpired)
    }
}
