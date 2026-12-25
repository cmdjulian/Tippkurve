package io.github.cmdjulian.tippkurve.bonus

import io.github.cmdjulian.tippkurve.kicktipp.BonusAnswer
import io.github.cmdjulian.tippkurve.kicktipp.BonusQuestion
import io.github.cmdjulian.tippkurve.kicktipp.LeagueTable
import io.github.cmdjulian.tippkurve.kicktipp.TableTeam
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BonusTrendTest {
    private fun table(played: Int = 3) = LeagueTable((1..18).map { TableTeam("Team $it", played) }, bonusPointsPerAnswer = 4)
    private val codes = (1..18).associate { "T$it" to "Team $it" }

    private fun question(text: String, vararg answers: List<String>, results: List<String> = emptyList()) = BonusQuestion(
        id = "1",
        deadline = "",
        question = text,
        results = results,
        pointsRule = "",
        answers = answers.mapIndexed { index, tips -> BonusAnswer("p$index", "P$index", tips, 0, 0) },
    )

    private fun teams(text: String, slots: Int = 1, played: Int = 3) =
        bonusTrend(question(text, List(slots) { "T${it + 1}" }), table(played), codes)?.teams

    @Test
    fun understandsQuestionsAboutTheTable() {
        assertEquals(listOf("Team 16", "Team 17", "Team 18"), teams("Welche Mannschaften belegen die Plätze 16-18?", 3))
        assertEquals(listOf("Team 13", "Team 14"), teams("Welche Teams belegen die Plätze 13 und 14?", 2))
        assertEquals(listOf("Team 5"), teams("Wer landet auf Platz 5?"))
        assertEquals(listOf("Team 1"), teams("Wer wird Deutscher Meister?"))
        assertEquals(listOf("Team 2"), teams("Wer wird Vizemeister?"))
        assertEquals(listOf("Team 1", "Team 2", "Team 3", "Team 4"), teams("Wer landet in den Top 4?", 4))
        assertEquals(listOf("Team 17", "Team 18"), teams("Wer sind die Absteiger?", 2))
        assertEquals(listOf("Team 16", "Team 17", "Team 18"), teams("Wer belegt die letzten drei Plätze?", 3))
        assertEquals(listOf("Team 18"), teams("Wer steigt als Tabellenletzter ab?"))
    }

    @Test
    fun halfwayChampionOnlyCountsInTheFirstHalf() {
        assertEquals(listOf("Team 1"), teams("Wer wird Herbstmeister?", played = 17))
        assertNull(teams("Wer wird Herbstmeister?", played = 18))
    }

    @Test
    fun staysSilentOnEverythingElse() {
        listOf(
            "Welche Mannschaft stellt den Spieler mit den meisten Toren?",
            "Wo findet der erste Trainerwechsel statt?",
            "Wer wird Europameister?",
            "Wer erreicht das Halbfinale?",
            "Wer gewinnt die Gruppe A?",
            "Wer wird Pokalsieger?",
            "Wie viele Punkte hat der Meister?",
            "Wer bringt den Kuchen mit?",
            "Wer belegt Platz 40?",
        ).forEach { assertNull(teams(it), it) }
    }

    @Test
    fun countsHitsInAnyOrder() {
        val trend = bonusTrend(
            question("Plätze 16-18?", listOf("T18", "T2", "T16"), listOf("T1", "T2", "T3"), listOf("XYZ"), emptyList()),
            table(),
            codes,
        )!!
        assertEquals(mapOf("p0" to 2, "p1" to 0), trend.hits)
        assertEquals(8, trend.points("p0"))
        assertNull(trend.points("p2"))
    }

    @Test
    fun needsATableOfTheSameCompetitionAndAnUndecidedQuestion() {
        assertNull(bonusTrend(question("Wer wird Meister?", listOf("PSG")), table(), codes))
        assertNull(bonusTrend(question("Wer wird Meister?", listOf("T1")), null, codes))
        assertNull(bonusTrend(question("Wer wird Meister?", listOf("T1")), table(played = 0), codes))
        assertNull(bonusTrend(question("Wer wird Meister?", listOf("T1"), results = listOf("Team 1")), table(), codes))
    }
}
