package io.github.cmdjulian.tippkurve.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.extraColors
import io.github.cmdjulian.tippkurve.kicktipp.FieldKind
import io.github.cmdjulian.tippkurve.ui.ActionIcon
import io.github.cmdjulian.tippkurve.ui.AppIcon
import io.github.cmdjulian.tippkurve.ui.Chevron
import io.github.cmdjulian.tippkurve.ui.ChevronDirection

/** From this width on, a table has real columns. */
private val columnsBreakpoint = 620.dp

/** A cell with a longer text needs a card of its own. */
private const val MAX_CELL_TEXT = 44
private const val MIN_WEIGHT = 9
private const val MAX_WEIGHT = 34

private val AdminCell.isLarge: Boolean get() = table != null || fields.isNotEmpty() || links.isNotEmpty() || text.length > MAX_CELL_TEXT

private val AdminBlock.Table.isPlain: Boolean
    get() = columns.size > 1 && rows.all { row -> row.cells.all { it.table == null && it.text.length <= MAX_CELL_TEXT } }

/** The rows of a table in columns, or as cards if there is no room for them. [state] is that of the form around it. */
@Composable
internal fun AdminTablePanel(table: AdminBlock.Table, state: AdminFormState?, onOpen: (AdminLink, Boolean) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val inColumns = maxWidth >= columnsBreakpoint && table.isPlain
        Column(verticalArrangement = Arrangement.spacedBy(if (inColumns) 4.dp else 8.dp)) {
            if (inColumns) HeaderLine(table, onOpen)
            table.rows.forEach { row ->
                when {
                    row.isHeading -> Text(
                        row.cells.joinToString(" ") { it.text }.trim(),
                        Modifier.padding(start = 4.dp, top = 8.dp),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )

                    inColumns -> RowLine(table, row, state, onOpen)

                    else -> RowCard(table, row, state, onOpen)
                }
            }
        }
    }
}

/** Many columns get more room than a text should have. */
internal val AdminBlock.Table.isWide: Boolean get() = isPlain && columns.size > 4

private fun AdminBlock.Table.weight(index: Int): Float =
    maxOf(columns[index].title.length, rows.maxOfOrNull { it.cells[index].text.length } ?: 0).coerceIn(MIN_WEIGHT, MAX_WEIGHT).toFloat()

/** Numbers and results read best in the middle of their column. */
private fun AdminBlock.Table.isNumeric(index: Int): Boolean =
    index != titleColumn && rows.all { row -> row.cells[index].let { it.text.length <= 6 && it.text.none(Char::isLetter) && it.table == null } }

@Composable
private fun HeaderLine(table: AdminBlock.Table, onOpen: (AdminLink, Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        table.columns.forEachIndexed { index, column ->
            Text(
                column.title,
                Modifier
                    .weight(table.weight(index))
                    .then(column.sort?.let { sort -> Modifier.clickable(onClickLabel = "Danach sortieren") { onOpen(sort, true) } } ?: Modifier),
                style = MaterialTheme.typography.labelMedium,
                color = if (column.isSorted) colors.primary else colors.onSurfaceVariant,
                fontWeight = if (column.isSorted) FontWeight.Black else null,
                textAlign = if (table.isNumeric(index)) TextAlign.End else TextAlign.Start,
            )
        }
        if (table.rows.any { it.link != null }) Spacer(Modifier.width(16.dp))
    }
}

@Composable
private fun rowModifier(row: AdminRow, onOpen: (AdminLink, Boolean) -> Unit): Modifier {
    val shape = RoundedCornerShape(12.dp)
    return Modifier
        .fillMaxWidth()
        .clip(shape)
        .background(MaterialTheme.colorScheme.surfaceVariant)
        .border(1.dp, MaterialTheme.extraColors.cardBorder, shape)
        .then(row.link?.let { link -> Modifier.clickable { onOpen(link, false) } } ?: Modifier)
}

@Composable
private fun RowLine(table: AdminBlock.Table, row: AdminRow, state: AdminFormState?, onOpen: (AdminLink, Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        rowModifier(row, onOpen).heightIn(min = 46.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        row.cells.forEachIndexed { index, cell ->
            val isTitle = index == table.titleColumn
            val isNumeric = table.isNumeric(index)
            Column(Modifier.weight(table.weight(index)), horizontalAlignment = if (isNumeric) Alignment.End else Alignment.Start) {
                if (cell.text.isNotEmpty()) {
                    Text(
                        cell.text,
                        color = if (isTitle || isNumeric) colors.onSurface else colors.onSurfaceVariant,
                        fontWeight = if (isTitle || isNumeric) FontWeight.Bold else null,
                        style = if (isTitle || isNumeric) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                    )
                }
                CellControls(table, row, index, state, onOpen)
            }
        }
        when {
            row.link != null -> Chevron(ChevronDirection.Right, colors.primary, size = 16.dp)
            table.rows.any { it.link != null } -> Spacer(Modifier.width(16.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RowCard(table: AdminBlock.Table, row: AdminRow, state: AdminFormState?, onOpen: (AdminLink, Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        rowModifier(row, onOpen).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val title = row.cells[table.titleColumn]
            // Something short, such as the points or the result, fits next to the name.
            val aside =
                row.cells.indices.singleOrNull {
                    it != table.titleColumn && table.isNumeric(it) &&
                        table.rows.all { other -> other.cells[it].fields.isEmpty() && other.cells[it].links.isEmpty() }
                }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title.text.substringBefore('\n'), fontWeight = FontWeight.Bold)
                    title.text.substringAfter('\n', "").takeIf(String::isNotEmpty)?.let { LongText(it) }
                }
                aside?.let {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(row.cells[it].text, Modifier.alignByBaseline(), fontWeight = FontWeight.Black)
                        Text(
                            table.columns[it].title,
                            Modifier.alignByBaseline(),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
            CellControls(table, row, table.titleColumn, state, onOpen)
            val others = row.cells.indices.filter { it != table.titleColumn && it != aside && !row.cells[it].isEmpty }
            val (large, small) = others.partition {
                row.cells[it].isLarge
            }
            if (small.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    small.forEach { LabeledText(table.columns[it].title, row.cells[it].text) }
                }
            }
            large.forEach { index ->
                val cell = row.cells[index]
                if (cell.fields.isEmpty() && cell.links.isEmpty()) {
                    if (cell.text.isNotEmpty()) LongText(cell.text)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(table.columns[index].title, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                            if (cell.text.isNotEmpty()) Text(cell.text)
                        }
                        Column(Modifier.widthIn(max = 200.dp), horizontalAlignment = Alignment.End) { CellControls(table, row, index, state, onOpen) }
                    }
                }
                cell.table?.let { SmallTable(it) }
            }
        }
        if (row.link != null) Chevron(ChevronDirection.Right, colors.primary, size = 16.dp)
    }
}

@Composable
private fun LabeledText(label: String, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label.isNotEmpty()) Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun CellControls(table: AdminBlock.Table, row: AdminRow, index: Int, state: AdminFormState?, onOpen: (AdminLink, Boolean) -> Unit) {
    val cell = row.cells[index]
    if (state != null) {
        cell.fields.forEach { ref ->
            val field = state.form.field(ref.name) ?: return@forEach
            val label = listOf(row.cells[table.titleColumn].text, table.columns[index].title).filter(String::isNotEmpty).joinToString(", ")
            val option = field.options.find { it.value == ref.option }?.text.orEmpty()
            Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AdminControl(
                    field,
                    state.values(field.name),
                    label.ifEmpty { option },
                    state.isEnabled(field),
                    when {
                        field.isShort -> Modifier.width(72.dp)
                        field.kind == FieldKind.Select || field.kind == FieldKind.Text || field.kind == FieldKind.Multiline -> Modifier.fillMaxWidth()
                        else -> Modifier
                    },
                    option = ref.option,
                ) { state.onChange(field.name, it) }
                // Several choices in one cell only differ in their names.
                if (cell.fields.size > 1 && option.isNotEmpty() && option !in cell.text) Text(option)
            }
            state.errors[field.name]?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
        }
    }
    cell.links.forEach { link ->
        when {
            link.risk == Risk.Destructive -> ActionIcon(AppIcon.Delete, link.text, color = MaterialTheme.colorScheme.error) { onOpen(link, false) }

            link.text.length <= MAX_CELL_TEXT -> Text(
                link.text.takeIf { it != cell.text } ?: "Öffnen",
                Modifier.clip(RoundedCornerShape(8.dp)).clickable { onOpen(link, false) }.padding(4.dp),
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )

            else -> ActionIcon(AppIcon.Open, link.text) { onOpen(link, false) }
        }
    }
}

/** A table inside of a card, such as the points for every kind of result. It is turned around if that makes it narrower. */
@Composable
private fun SmallTable(table: AdminBlock.Table) {
    val colors = MaterialTheme.colorScheme
    val lines = listOf(table.columns.map(AdminColumn::title)) + table.rows.map { row -> row.cells.map(AdminCell::text) }
    val shown = if (lines.size < table.columns.size) table.columns.indices.map { column -> lines.map { it[column] } } else lines
    val weights = shown.first().indices.map { column -> shown.maxOf { it[column].length }.coerceAtLeast(MIN_WEIGHT).toFloat() }
    Column(Modifier.widthIn(max = 400.dp).clip(RoundedCornerShape(10.dp)).background(colors.surface).padding(horizontal = 12.dp, vertical = 6.dp)) {
        shown.forEachIndexed { index, line ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                line.forEachIndexed { column, text ->
                    val isHeader = index == 0 || column == 0
                    Text(
                        text,
                        Modifier.weight(weights[column]),
                        style = if (index == 0) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium,
                        color = if (isHeader) colors.onSurfaceVariant else colors.onSurface,
                        fontWeight = if (isHeader) null else FontWeight.Bold,
                        textAlign = if (column == 0) TextAlign.Start else TextAlign.Center,
                    )
                }
            }
        }
    }
}
