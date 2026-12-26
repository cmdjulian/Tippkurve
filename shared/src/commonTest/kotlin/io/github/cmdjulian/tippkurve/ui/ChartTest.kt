package io.github.cmdjulian.tippkurve.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class ChartTest {
    @Test
    fun ticksAreRound() {
        assertEquals(listOf(0, 50, 100), axisTicks(149))
        assertEquals(listOf(0, 5, 10, 15), axisTicks(17))
        assertEquals(listOf(0, 1), axisTicks(1))
        assertEquals(listOf(130, 135, 140, 145, 150), axisTicks(153, minimum = 129))
        assertEquals(listOf(0, 100, 200, 300), axisTicks(394))
    }
}
