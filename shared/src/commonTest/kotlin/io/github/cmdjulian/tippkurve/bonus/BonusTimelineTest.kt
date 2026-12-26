package io.github.cmdjulian.tippkurve.bonus

import io.github.cmdjulian.tippkurve.analytics.seasonStats
import io.github.cmdjulian.tippkurve.kicktipp.BonusAnswer
import io.github.cmdjulian.tippkurve.kicktipp.BonusQuestion
import io.github.cmdjulian.tippkurve.kicktipp.SeasonOverview
import io.github.cmdjulian.tippkurve.kicktipp.SeasonPlayer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BonusTimelineTest {
    private fun player(id: String, bonus: Int, vararg points: Int) = SeasonPlayer(
        id,
        1,
        id,
        points.withIndex().associate { (index, value) -> index + 1 to value },
        bonus,
        points.sum() + bonus,
    )

    private fun question(id: String, text: String, vararg points: Pair<String, Int>, decided: Boolean = true) = BonusQuestion(
        id,
        "28.08.26 20:30",
        text,
        if (decided) listOf("X") else emptyList(),
        "",
        points.map { (name, value) -> BonusAnswer(name, name, listOf("X"), value, 0) },
    )

    private val stats = seasonStats(SeasonOverview(listOf(player("a", 4, 10, 10, 10), player("b", 6, 5, 5, 5)), null))

    @Test
    fun pointsJumpAfterTheMatchdayThatDecidedThem() {
        val questions = listOf(question("1", "Erster Trainerwechsel?", "a" to 4, "b" to 0))
        val curve = SeasonCurve(stats, bonusJumps(stats, questions, mapOf("1" to 2)), forecast = mapOf("a" to 0, "b" to 8))
        val (a, b) = stats.players
        assertEquals(listOf(10, 20, 34), stats.matchdays.indices.map { curve.before(a, it) })
        assertEquals(listOf(10, 24, 34), stats.matchdays.indices.map { curve.at(a, it) })
        // The points without a question follow at the end, so that the curve meets the ranking.
        assertEquals(21, curve.at(b, 2))
        assertEquals(29, curve.at(b, 3))
        assertEquals(listOf(1, 2), curve.jumps.map(BonusJump::index))
        assertEquals(34, curve.maximum)
    }

    @Test
    fun saysIfTheDateIsUnknown() {
        val jump = bonusJumps(
            stats,
            listOf(
                question("1", "Wer wird Meister?", "a" to 4, "b" to 4),
                question("2", "Wer fällt vom Rad?", "b" to 2),
                question("3", "Offen?", "a" to 9, decided = false),
            ),
            emptyMap(),
        ).single()
        assertEquals(listOf("Wer wird Meister?", "Wer fällt vom Rad? (Zeitpunkt unbekannt)"), jump.titles)
        assertEquals(mapOf("a" to 4, "b" to 6), jump.points)
        assertTrue(jump.index == 2)
    }

    @Test
    fun readsCoachChangesFromWikipedia() {
        val changes = parseCoachChanges(
            """
            {| class="wikitable"
            |+ Trainerwechsel
            |-
            ! Nach Spieltag !! Verein !! Platz !! Neuer Cheftrainer !! Quelle
            |-
            |style="text-align:center"| {{0}}3
            | rowspan="2"| Borussia Mönchengladbach
            |style="text-align:center"| 17.
            | <small>Polanski</small> → [[Jan-Moritz Lichte]] <small>(interim)</small>
            |-
            |style="text-align:center"| {{0}}4
            |style="text-align:center"| 18.
            | <small>Lichte (interim)</small> → [[Alexander Blessin]]
            |-
            |style="text-align:center"| 11
            | 1. FC Union Berlin
            |style="text-align:center"| 17.
            |}
            |-
            | 12
            | Anderer Verein
            """.trimIndent(),
        )
        assertEquals(listOf(CoachChange(3, "Borussia Mönchengladbach"), CoachChange(11, "1. FC Union Berlin")), changes)
        assertEquals(3, changes.matchdayFor(listOf("Bor. Mönchengladbach")))
        assertEquals(null, changes.matchdayFor(listOf("FC Bayern München")))
        assertEquals(emptyList(), parseCoachChanges("nichts"))
    }
}
