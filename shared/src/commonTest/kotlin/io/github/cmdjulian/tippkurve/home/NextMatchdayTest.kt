package io.github.cmdjulian.tippkurve.home

import io.github.cmdjulian.tippkurve.kicktipp.OwnTip
import io.github.cmdjulian.tippkurve.kicktipp.OwnTips
import io.github.cmdjulian.tippkurve.kicktipp.Season
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NextMatchdayTest {
    private fun day(matchday: Int, editable: Boolean) =
        OwnTips(matchday, listOf(OwnTip("08.01.27 20:30", "A", "B", tip = null, editable = editable)))

    @Test
    fun skipsMatchdaysThatAreOver() {
        assertEquals(15, HomeState(upcoming = listOf(day(14, editable = false), day(15, editable = true))).nextMatchday)
    }

    @Test
    fun staysOnTheLastMatchdayAtTheEndOfTheSeason() {
        assertEquals(34, HomeState(upcoming = listOf(day(34, editable = false))).nextMatchday)
    }

    @Test
    fun isUnknownWhileLoadingAndInArchivedSeasons() {
        assertNull(HomeState().nextMatchday)
        assertNull(HomeState(season = Season("1", "2025/26"), upcoming = listOf(day(15, editable = true))).nextMatchday)
    }
}
