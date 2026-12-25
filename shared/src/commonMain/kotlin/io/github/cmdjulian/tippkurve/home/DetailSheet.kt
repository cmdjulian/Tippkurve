package io.github.cmdjulian.tippkurve.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal data class DetailRow(
    val name: String,
    val isMe: Boolean,
    val answer: String,
    val points: String,
    val totalPoints: Int,
)

internal fun pointsText(points: Int?): String = when {
    points == null -> "–"
    points > 0 -> "+$points"
    else -> "0"
}

/** What everybody in the group answered to one match or bonus question. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DetailSheet(title: String, subtitle: String, rows: List<DetailRow>, pointsTitle: String = "Punkte", onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = colors.surfaceVariant) {
        LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp)) {
            item {
                Column(Modifier.padding(bottom = 16.dp)) {
                    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                    Text(subtitle, color = colors.onSurfaceVariant)
                    if (rows.none { it.answer.isNotEmpty() && !it.isMe }) {
                        Text(
                            "Die Tipps der anderen zeigt Kicktipp erst nach Ablauf der Tippzeit.",
                            Modifier.padding(top = 8.dp),
                            color = colors.secondary,
                        )
                    }
                }
            }
            item { SheetLine("Name", "Tipp", pointsTitle, "Gesamt", isMe = false, isHeader = true) }
            items(rows) { row ->
                HorizontalDivider(color = colors.onSurfaceVariant.copy(alpha = 0.2f))
                SheetLine(
                    name = row.name,
                    answer = row.answer.ifEmpty { "–" },
                    points = row.points,
                    total = "${row.totalPoints}",
                    isMe = row.isMe,
                )
            }
        }
    }
}

@Composable
private fun SheetLine(
    name: String,
    answer: String,
    points: String,
    total: String,
    isMe: Boolean,
    isHeader: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val style = if (isHeader) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyLarge
    val muted = colors.onSurfaceVariant
    Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            name,
            Modifier.weight(1f),
            style = style,
            color = if (isMe) colors.primary else if (isHeader) muted else colors.onSurface,
            fontWeight = if (isMe) FontWeight.Black else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            answer,
            Modifier.weight(1f).padding(horizontal = 6.dp),
            style = style,
            color = if (isHeader) muted else colors.onSurface,
        )
        Text(
            points,
            Modifier.width(64.dp),
            style = style,
            color = if (points.startsWith("+")) colors.secondary else muted,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.End,
        )
        Text(total, Modifier.width(56.dp), style = style, color = muted, textAlign = TextAlign.End)
    }
}
