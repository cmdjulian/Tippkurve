package io.github.cmdjulian.tippkurve.kicktipp

import kotlin.test.Test
import kotlin.test.assertEquals

class FinalsTest {
    private fun match(kickoff: String, home: String, away: String) = MatchResult(kickoff, home, away, null, finished = false)

    private fun stages(label: String, vararg matches: MatchResult) =
        MatchdayOverview(15, label, 15, matches.toList(), emptyList(), emptyMap()).let { round ->
            matches.map { round.stageOf(it.home, it.away) }
        }

    @Test
    fun tellsTheMatchForThirdPlaceFromTheFinal() {
        val third = match("18.07.26 23:00", "Frankreich", "England")
        val final = match("19.07.26 21:00", "Spanien", "Argentinien")
        assertEquals(listOf<String?>("Spiel um Platz 3", "Finale"), stages("Finale", third, final))
        assertEquals(listOf<String?>("Finale", "Spiel um Platz 3"), stages("Finale", final, third))
        assertEquals(listOf<String?>(null, null), stages("Halbfinale", third, final))
        assertEquals(listOf<String?>(null), stages("Finale", final))
    }

    @Test
    fun neverGuesses() {
        // Two legs of the same final.
        assertEquals(listOf<String?>(null, null), stages("Finale", match("18.05.26 21:00", "A", "B"), match("25.05.26 21:00", "B", "A")))
        assertEquals(listOf<String?>(null, null), stages("Finale", match("18.05.26 21:00", "A", "B"), match("18.05.26 21:00", "C", "D")))
        assertEquals(listOf<String?>(null, null), stages("Finale", match("", "A", "B"), match("18.05.26 21:00", "C", "D")))
    }
}
