package io.github.cmdjulian.tippkurve.league

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.extraColors
import io.github.cmdjulian.tippkurve.home.CardGrid
import io.github.cmdjulian.tippkurve.home.Message
import io.github.cmdjulian.tippkurve.home.Panel

private val positionWidth = 32.dp

/** From this width on, a table has room for wins, draws and losses. */
private val allColumnsWidth = 560.dp

private val TableColumn.width: Dp
    get() = when (this) {
        TableColumn.Goals -> 54.dp
        TableColumn.Difference -> 40.dp
        TableColumn.Points -> 38.dp
        else -> 28.dp
    }

/** One card for each table. [competition] is its title if there is nothing to choose from. */
@Composable
internal fun TeamTablesPanel(tables: LeagueTables, competition: String) {
    val shown = tables.tables.filter { it.rows.isNotEmpty() }
    if (shown.isEmpty()) return Message("Für diesen Wettbewerb hat Kicktipp keine Tabelle.")
    BoxWithConstraints {
        val isWide = maxWidth >= allColumnsWidth && shown.size == 1
        key(tables) {
            CardGrid(maxColumns = if (shown.size == 1) 1 else 2) {
                items(shown) { TeamTablePanel(it, it.title.ifEmpty { competition }, showAll = isWide) }
            }
        }
    }
}

@Composable
private fun TeamTablePanel(table: TeamTable, title: String, showAll: Boolean) {
    val colors = MaterialTheme.colorScheme
    val columns = table.columns.filter { showAll || !it.isMinor }
    Panel {
        if (title.isNotEmpty()) Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
        val headerStyle = MaterialTheme.typography.labelMedium
        Row(Modifier.fillMaxWidth()) {
            Text("", Modifier.width(positionWidth))
            Text("Team", Modifier.weight(1f), colors.onSurfaceVariant, style = headerStyle)
            columns.forEach { column ->
                val description = Modifier.semantics { contentDescription = column.description }
                Cell(column.shortTitle, column, showAll, colors.onSurfaceVariant, headerStyle, modifier = description)
            }
        }
        table.rows.forEach { row ->
            HorizontalDivider(color = MaterialTheme.extraColors.cardBorder)
            TeamLine(row, columns, showAll)
        }
    }
}

@Composable
private fun TeamLine(row: TeamRow, columns: List<TableColumn>, isRoomy: Boolean) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodyMedium
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(row.position, Modifier.width(positionWidth), colors.onSurfaceVariant, fontWeight = FontWeight.Bold, style = style, maxLines = 1)
        Text(row.team, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, style = style, maxLines = 2, overflow = TextOverflow.Ellipsis)
        columns.forEach { column ->
            val value = row.values[column].orEmpty().ifEmpty { "–" }
            when (column) {
                TableColumn.Points -> Cell(value, column, isRoomy, colors.onSurface, style, FontWeight.Black)
                TableColumn.Difference -> Cell(signed(value), column, isRoomy, colors.onSurface, style)
                else -> Cell(value, column, isRoomy, colors.onSurfaceVariant, style)
            }
        }
    }
}

@Composable
private fun Cell(
    text: String,
    column: TableColumn,
    isRoomy: Boolean,
    color: Color,
    style: TextStyle,
    weight: FontWeight = FontWeight.Medium,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        modifier.width(if (isRoomy) column.width + 12.dp else column.width),
        color,
        style = style,
        fontWeight = weight,
        textAlign = TextAlign.End,
        maxLines = 1,
        softWrap = false,
    )
}

/** "+3" and "−3" are easier to tell apart than "3" and "-3". */
private fun signed(value: String): String = when {
    (value.toIntOrNull() ?: 0) > 0 -> "+${value.removePrefix("+")}"
    else -> value.replace('-', '−')
}
