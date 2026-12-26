package io.github.cmdjulian.tippkurve.league

import io.github.cmdjulian.tippkurve.kicktipp.KicktippException
import io.github.cmdjulian.tippkurve.kicktipp.Score
import io.github.cmdjulian.tippkurve.kicktipp.TipRule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class LeagueParserTest {
    private val tournament = fixturesPage(
        matchday = 2,
        rows = listOf(
            listOf("08.01.27 18:00", "08.01.27 12:00", "Nordland", "Südland", "A", result("3", "4", "kicktipp-abpfiff", " n.E."), "3 - 5 Punkte"),
            listOf("", "", "Westland", "Ostland", "Gruppe B", result("1", "0"), "2 - 4 Punkte"),
            listOf("07.01.27 20:30", "07.01.27 20:30", "Inselreich", "Bergland", "", result("-", "-"), "2 - 4 Punkte"),
            listOf("offen", "", "Seeland", "Talland", "", "", ""),
            listOf("Kein Spiel"),
        ),
        extraColumn = true,
    )

    @Test
    fun readsFixtures() {
        val day = assertNotNull(LeagueParser.fixtures(tournament))
        assertEquals(2, day.matchday)
        assertEquals(3, day.overview.lastMatchday)
        assertEquals("2. Spieltag", day.overview.label)
        assertEquals("5", day.seasonId)
        assertFalse(day.isFinished)
        val (first, second, third) = day.fixtures
        assertEquals(4, day.fixtures.size)
        assertEquals(Score(3, 4), first.match.score)
        assertEquals("08.01.27 12:00", first.deadline)
        assertEquals("n.E.", first.resultNote)
        assertEquals("Gruppe A", first.stage)
        assertEquals("3 - 5 Punkte", first.rule)
        assertFalse(first.isLive)
        assertEquals("08.01.27 18:00", second.match.kickoff)
        assertEquals("Gruppe B", second.stage)
        assertTrue(second.isLive)
        assertNull(second.deadline)
        assertNull(third.match.score)
        assertNull(first.deadlineNote) // It is over.
        assertNull(third.deadlineNote)
        assertEquals("Tippschluss 19:30 Uhr", third.copy(deadline = "07.01.27 19:30").deadlineNote)
        assertEquals("Tippschluss 06.01.27 19:30 Uhr", third.copy(deadline = "06.01.27 19:30").deadlineNote)
        assertEquals("", third.resultNote)
    }

    @Test
    fun tellsBonusQuestionsFromFixtures() = assertNull(LeagueParser.fixtures(bonusPage))

    @Test
    fun sortsFixturesByDayAndTime() {
        val fixtures = assertNotNull(LeagueParser.fixtures(tournament)).fixtures
        val dates = fixtureDates(fixtures, Instant.parse("2027-01-07T23:59:00Z"))
        assertEquals(listOf("Heute, 07.01.2027", "Morgen, 08.01.2027", "Termin offen"), dates.map { it.title })
        assertEquals(listOf("18:00 Uhr"), dates[1].times.map { it.time })
        assertEquals(listOf("Nordland", "Westland"), dates[1].times.single().fixtures.map { it.match.home })
        val later = fixtureDates(fixtures, Instant.parse("2027-01-09T00:00:00Z"))
        assertEquals(listOf("Donnerstag, 07.01.2027", "Gestern, 08.01.2027"), later.dropLast(1).map { it.title })
    }

    @Test
    fun readsTheLeagueTable() {
        val page = LeagueParser.tables(tablesPage("heim", teamTable(teamRow("1.", "Nordstadt", 9), teamRow("", "Südheim", 9))), "/runde/tabellen")
        assertEquals(listOf("Liga" to true, "Pokal" to false), page.competitions.map { it.label to it.isOpen })
        assertEquals(listOf("Gesamt" to false, "Heim" to true), page.options.map { it.label to it.isOpen })
        assertEquals("/runde/tabellen?option=heim&saisonId=1", page.options.last().path)
        val table = page.tables.single()
        assertEquals("", table.title)
        assertEquals(listOf(TableColumn.Played, TableColumn.Goals, TableColumn.Difference, TableColumn.Points), table.columns)
        assertEquals(listOf("1.", "1."), table.rows.map(TeamRow::position))
        assertEquals("Südheim", table.rows.last().team)
        assertEquals(
            mapOf(TableColumn.Played to "4", TableColumn.Goals to "7:3", TableColumn.Difference to "4", TableColumn.Points to "9"),
            table.rows.first().values,
        )
    }

    @Test
    fun readsTheTablesOfATournament() {
        val table = teamTable(teamRow("1.", "Nordland", 9))
        val named = table.replaceFirst("""class="mannschaft"></th>""", """class="mannschaft">Gruppe C</th>""")
        val page = LeagueParser.tables(tablesPage("gesamt", "<h2>Gruppe A</h2>$table<div>Gruppe B</div><div>$table</div>$named$table"), "/runde/tabellen")
        assertEquals(listOf("Gruppe A", "Gruppe B", "Gruppe C", ""), page.tables.map(TeamTable::title))
        assertEquals(emptyList(), LeagueParser.tables(tablesPage("gesamt", ""), "/runde/tabellen").tables)
        assertFailsWith<KicktippException.UnexpectedPage> { LeagueParser.tables("<p>Wartung</p>", "/runde/tabellen") }
    }

    @Test
    fun readsEverythingTheRulesSay() {
        val rules = LeagueParser.rules(rulesPage, "/runde/spielregeln")
        assertEquals(listOf("Tippmodus", "0 Minuten Vorlaufzeit", "4 Punkte", "2 - 4 Punkte"), rules.map(RuleSection::name))
        assertEquals(listOf("", "Tippabgaberegel", "Punkteregel", "Punkteregel"), rules.map(RuleSection::kind))
        val mode = assertNotNull(rules[0].blocks.single() as? RuleBlock.Paragraph)
        assertEquals(listOf(RulePart("Es wird das "), RulePart("genaue Ergebnis", isBold = true), RulePart(" getippt.")), mode.parts)
        val deadline = rules[1].blocks.map { it as RuleBlock.Paragraph }
        assertEquals(listOf("Die Tippzeit endet 0 Minuten", "vor dem Termin.", "Immer"), deadline.map { line -> line.parts.joinToString("") { it.text } })
        assertEquals(listOf(false, false, true), deadline.map { it.isListItem })
        val points = rules.last()
        assertEquals(
            RuleBlock.Table(listOf("", "Tendenz", "Tordifferenz", "Ergebnis"), listOf(listOf("Sieg", "2", "3", "4"), listOf("Unentschieden", "2", "-", "4"))),
            points.blocks.single(),
        )
        assertEquals(TipRule(2, 3, 4, 2, 4, usesQuota = false), points.tipRule)
        assertEquals("/runde/punkteregelerklaerung/7", points.explanationPath)
        assertEquals(listOf("2 - 4 Punkte", "4 Punkte", "0 Minuten Vorlaufzeit", "Tippmodus"), inReadingOrder(rules).map(RuleSection::name))
        assertFailsWith<KicktippException.UnexpectedPage> { LeagueParser.rules("<p>Wartung</p>", "/runde/spielregeln") }
    }

    @Test
    fun readsTextWithoutHeadings() {
        val section = LeagueParser.rules(explanationPage, "/runde/punkteregelerklaerung/7").single()
        assertEquals("", section.title)
        assertEquals(RuleBlock.Table(emptyList(), listOf(listOf("2:1", "4"), listOf("Summe", ""))), section.blocks.last())
    }

    @Test
    fun explainsRulesWithExamples() {
        val rule = TipRule(2, 3, 4, 2, 4, usesQuota = false)
        assertEquals(listOf(listOf(4, 3, 2, 0), listOf(4, 2, 0)), rule.examples().map { of -> of.examples.map(RuleExample::points) })
        assertEquals(emptyList(), rule.copy(usesQuota = true).examples())
    }
}
