package io.github.cmdjulian.tippkurve.league

import io.github.cmdjulian.tippkurve.kicktipp.KicktippException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class LeagueRepositoryTest {
    @Test
    fun asksForTheMatchesIfKicktippOpensTheBonusQuestions(): Unit = runTest {
        val pages = FakePages("/runde/tippspielplan" to bonusPage, "/runde/tippspielplan?spieltagIndex=2" to matchdayPage(2, isFinished = true))
        assertEquals(2, LeagueRepository("runde", null, pages.http).fixtures(null, null).matchday)
        pages.pages["/runde/tippspielplan?spieltagIndex=2"] = bonusPage
        assertFailsWith<KicktippException.UnexpectedPage> { LeagueRepository("runde", null, pages.http).fixtures(null, null) }
    }

    @Test
    fun closesTheArchiveAfterEveryPage(): Unit = runTest {
        val pages = FakePages(
            "/runde/tippspielplan?tippsaisonId=4" to matchdayPage(3, isFinished = true),
            "/runde/tippspielplan?tippsaisonId=4&spieltagIndex=1" to matchdayPage(1, isFinished = true),
            "/runde/tabellen?tippsaisonId=4" to tablesPage("gesamt", ""),
            "/runde/tabellen?saisonId=1&option=heim&tippsaisonId=4" to tablesPage("heim", ""),
            "/runde/spielregeln?tippsaisonId=4" to rulesPage,
        )
        val archive = LeagueRepository("runde", "4", pages.http)
        assertEquals(3, archive.fixtures(null, null).matchday)
        assertEquals(1, archive.fixtures(1, "5").matchday)
        archive.tables(null)
        assertEquals(true, archive.tables("/runde/tabellen?saisonId=1&option=heim").options.last().isOpen)
        assertEquals(4, archive.rules().size)
        assertEquals(10, pages.requests.size)
        assertEquals(listOf("/runde/gesamtuebersicht?archivClose=true"), pages.requests.filterIndexed { index, _ -> index % 2 == 1 }.distinct())
    }

    @Test
    fun staysInTheGroup(): Unit = runTest {
        val pages = FakePages()
        val repository = LeagueRepository("runde", null, pages.http)
        assertFailsWith<KicktippException.UnexpectedPage> { repository.tables("https://example.org/runde/") }
        assertFailsWith<KicktippException.UnexpectedPage> { repository.rules("/andere/punkteregelerklaerung/7") }
        assertEquals(emptyList(), pages.requests)
    }
}
