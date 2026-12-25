package io.github.cmdjulian.tippkurve.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** From this window width on, the navigation moves from the top to the side. */
internal val sidebarBreakpoint = 840.dp

/** From this window width on, there is room for the ranking next to the tips. */
internal val sidePaneBreakpoint = 1100.dp

/** The one distance between cards, and between cards and the edges. */
internal val cardSpacing = 12.dp

internal class CardGridScope {
    internal class Card(val fullLine: Boolean, val content: @Composable () -> Unit)

    internal val cards = mutableListOf<Card>()

    fun item(content: @Composable () -> Unit) {
        cards += Card(fullLine = false, content)
    }

    /** An item across all columns. */
    fun fullLine(content: @Composable () -> Unit) {
        cards += Card(fullLine = true, content)
    }

    fun <T> items(items: List<T>, content: @Composable (T) -> Unit) = items.forEach { item { content(it) } }
}

/**
 * Cards in as many columns as fit, which is a plain list on a phone. All cards in a row have the same height,
 * so the content must support intrinsic measurements, except for [CardGridScope.fullLine].
 */
@Composable
internal fun CardGrid(minColumnWidth: Dp = 345.dp, maxColumns: Int = 4, content: CardGridScope.() -> Unit) {
    val cards = CardGridScope().apply(content).cards
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = ((maxWidth - cardSpacing) / (minColumnWidth + cardSpacing)).toInt().coerceIn(1, maxColumns)
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(cardSpacing),
            verticalArrangement = Arrangement.spacedBy(cardSpacing),
        ) {
            items(gridRows(cards, columns, CardGridScope.Card::fullLine)) { row ->
                if (columns == 1 || row.first().fullLine) {
                    row.first().content()
                } else {
                    Row(
                        Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(cardSpacing),
                    ) {
                        row.forEach { card ->
                            Box(Modifier.weight(1f).fillMaxHeight(), propagateMinConstraints = true) { card.content() }
                        }
                        // Keeps the columns of an incomplete last row aligned.
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

internal fun <T> gridRows(items: List<T>, columns: Int, isFullLine: (T) -> Boolean): List<List<T>> {
    val rows = mutableListOf<MutableList<T>>()
    items.forEach { item ->
        val last = rows.lastOrNull()
        if (last == null || isFullLine(item) || isFullLine(last.first()) || last.size == columns) {
            rows += mutableListOf(item)
        } else {
            last += item
        }
    }
    return rows
}
