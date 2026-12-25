package io.github.cmdjulian.tippkurve.home

import kotlin.test.Test
import kotlin.test.assertEquals

class GridRowsTest {
    @Test
    fun fullLinesInterruptTheColumns() {
        val rows = gridRows(listOf("HEAD", "a", "b", "c", "HEAD2", "d"), columns = 2) { it.startsWith("HEAD") }
        assertEquals(listOf(listOf("HEAD"), listOf("a", "b"), listOf("c"), listOf("HEAD2"), listOf("d")), rows)
        assertEquals(emptyList(), gridRows(emptyList<String>(), columns = 2) { false })
    }
}
