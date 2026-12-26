package io.github.cmdjulian.tippkurve.kicktipp

import kotlin.test.Test
import kotlin.test.assertEquals

class MatchdayNamesTest {
    private val names = MatchdayNames(mapOf(3 to "3. Spieltag", 12 to "Achtelfinale", 15 to "Finale", 16 to "Relegation"))

    @Test
    fun usesTheNamesOfTheLastRounds() {
        assertEquals(listOf("2. Spieltag", "Achtelfinale", "Finale"), listOf(2, 12, 15).map(names::of))
        assertEquals(listOf("3.", "1/8", "F", "16."), listOf(3, 12, 15, 16).map(names::short))
        assertEquals(listOf("den 3. Spieltag", "das Achtelfinale", "„Relegation“"), listOf(3, 12, 16).map(names::accusative))
    }
}
