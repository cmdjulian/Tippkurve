package io.github.cmdjulian.tippkurve.home

import io.github.cmdjulian.tippkurve.kicktipp.MatchdayOverview
import io.github.cmdjulian.tippkurve.kicktipp.OwnTips
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class MatchdayPagesTest {
    private fun overview(matchday: Int) = MatchdayOverview(matchday, "", 34, emptyList(), emptyList(), emptyMap())

    @Test
    fun showsLoadedMatchdays() {
        val next = MatchdayPage(overview(15), OwnTips(15, emptyList()))
        val state = HomeState(overview = overview(14), ownTips = OwnTips(14, emptyList()), pages = mapOf(15 to next))
        assertSame(state, state.on(14))
        assertEquals(state.copy(overview = next.overview, ownTips = next.ownTips), state.on(15))
        assertNull(state.on(13))
    }
}
