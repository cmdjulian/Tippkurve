package io.github.cmdjulian.tippkurve.home

import io.github.cmdjulian.tippkurve.kicktipp.OwnTip
import io.github.cmdjulian.tippkurve.kicktipp.OwnTips
import io.github.cmdjulian.tippkurve.kicktipp.Score
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class DueTipsTest {
    private fun open(kickoff: String) = OwnTip(kickoff, "A", "B", tip = null, editable = true)
    private fun tipped(kickoff: String) = OwnTip(kickoff, "A", "B", Score(1, 0), editable = true)

    @Test
    fun onlyCountsTheNextMatchdayWithMissingTips() {
        val missing = nextMissingTips(
            listOf(
                OwnTips(15, listOf(tipped("08.01.27 20:30"), open("09.01.27 15:30"), open("10.01.27 17:30"))),
                OwnTips(16, List(9) { open("12.01.27 20:30") }),
            ),
        )
        assertEquals(15, missing?.matchday)
        assertEquals(2, missing?.tips?.size)
        assertEquals(Instant.parse("2027-01-09T15:30:00Z"), missing?.start)
    }

    @Test
    fun aPostponedMatchDoesNotHideTheNextMatchday() {
        val matchdays = listOf(OwnTips(15, listOf(open("17.02.27 20:30"))), OwnTips(16, listOf(open("12.01.27 20:30"))))
        assertEquals(16, nextMissingTips(matchdays)?.matchday)
    }

    @Test
    fun nothingIsMissingIfEverythingIsTipped() {
        assertNull(nextMissingTips(listOf(OwnTips(15, listOf(tipped("08.01.27 20:30"))))))
    }

    @Test
    fun isDueOneDayBeforeTheFirstKickoff() {
        val missing = nextMissingTips(listOf(OwnTips(15, listOf(open("08.01.27 20:30")))))!!
        assertFalse(missing.isDue(Instant.parse("2027-01-07T20:29:00Z")))
        assertTrue(missing.isDue(Instant.parse("2027-01-07T20:30:00Z")))
    }

    @Test
    fun knowsGermanSummerTime() {
        fun german(utc: String) = germanTime(Instant.parse(utc)).toString()
        assertEquals("2027-01-07T20:30:00Z", german("2027-01-07T19:30:00Z"))
        assertEquals("2027-03-28T01:59:00Z", german("2027-03-28T00:59:00Z"))
        assertEquals("2027-03-28T03:00:00Z", german("2027-03-28T01:00:00Z"))
        assertEquals("2026-10-25T02:59:00Z", german("2026-10-25T00:59:00Z"))
        assertEquals("2026-10-25T02:00:00Z", german("2026-10-25T01:00:00Z"))
    }
}
