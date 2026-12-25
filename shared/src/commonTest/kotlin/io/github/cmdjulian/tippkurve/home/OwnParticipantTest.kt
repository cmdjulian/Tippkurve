package io.github.cmdjulian.tippkurve.home

import io.github.cmdjulian.tippkurve.kicktipp.MatchResult
import io.github.cmdjulian.tippkurve.kicktipp.MatchdayOverview
import io.github.cmdjulian.tippkurve.kicktipp.OwnTip
import io.github.cmdjulian.tippkurve.kicktipp.OwnTips
import io.github.cmdjulian.tippkurve.kicktipp.RankedTip
import io.github.cmdjulian.tippkurve.kicktipp.RankingRow
import io.github.cmdjulian.tippkurve.kicktipp.Score
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OwnParticipantTest {
    private fun row(name: String, vararg home: Int) =
        RankingRow(name, 1, 0, name, 0, 0, 0, home.map { RankedTip(Score(it, 0), 0) })

    private fun overview(vararg rows: RankingRow) = MatchdayOverview(
        matchday = 1,
        label = "",
        lastMatchday = 1,
        matches = (0..2).map { MatchResult("", "H$it", "A$it", null, finished = true) },
        ranking = rows.toList(),
        teamCodes = emptyMap(),
    )

    private fun own(title: String, vararg home: Int) =
        OwnTips(1, home.mapIndexed { i, goals -> OwnTip("", "H$i", "A$i", Score(goals, 0), editable = false) }, title)

    @Test
    fun usesTheTitleOfTheTipForm() {
        val overview = overview(row("Ian"), row("Julian"), row("Big Julian"))
        assertEquals("Julian", findOwnRow(overview, own("Tippabgabe Julian"))?.name)
        assertEquals("Big Julian", findOwnRow(overview, own("Tippabgabe Big Julian"))?.name)
    }

    @Test
    fun fallsBackToIdenticalTips() {
        val overview = overview(row("Anna", 1, 2, 3), row("Ben", 1, 2, 2))
        assertEquals("Ben", findOwnRow(overview, own("Tippabgabe", 1, 2, 2))?.name)
    }

    @Test
    fun neverGuesses() {
        assertNull(findOwnRow(overview(row("Anna", 1, 2, 3), row("Ben", 1, 2, 3)), own("Tippabgabe", 1, 2, 3)))
        assertNull(findOwnRow(overview(row("Anna", 1, 2, 3)), own("Tippabgabe", 1)))
    }
}
