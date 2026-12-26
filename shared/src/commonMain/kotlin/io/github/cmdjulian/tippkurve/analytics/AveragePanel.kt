package io.github.cmdjulian.tippkurve.analytics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.extraColors
import io.github.cmdjulian.tippkurve.home.Panel
import io.github.cmdjulian.tippkurve.ui.HINT_MARK
import io.github.cmdjulian.tippkurve.ui.Hint

private const val SHOWN_PLAYERS = 5

/** A smaller difference between form and average is no trend. */
private const val CLEAR_TREND = 0.5

/** How everybody's matchdays spread around their average. */
@Composable
internal fun AveragePanel(stats: SeasonStats, me: PlayerStats?, playerColors: Map<String, Color>) {
    val colors = MaterialTheme.colorScheme
    val sorted = stats.players.sortedByDescending(PlayerStats::average)
    var showAll by remember(stats) { mutableStateOf(false) }
    val shown = sorted.filterIndexed { index, player -> showAll || index < SHOWN_PLAYERS || player === me }
    val maximum = stats.players.maxOf { it.best?.points ?: 0 }.coerceAtLeast(1)
    Panel {
        Hint(
            "Jeder Punkt ist ein Spieltag. Je größer, desto öfter gab es dieses Ergebnis. Der Strich ist der eigene " +
                "Schnitt, die gestrichelte Linie der Schnitt der Runde. Der Pfeil zeigt die Form der letzten $FORM_MATCHDAYS Spieltage.",
        ) {
            Text("Durchschnitt im Vergleich$HINT_MARK", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        shown.forEach { player ->
            val isMe = player === me
            val color = playerColors[player.player.participantId] ?: colors.onSurfaceVariant
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    player.player.name,
                    Modifier.width(76.dp),
                    color = if (isMe) colors.primary else colors.onSurface,
                    fontWeight = if (isMe) FontWeight.Black else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val average = colors.secondary
                Canvas(Modifier.weight(1f).height(38.dp)) { spread(player, color, average, stats.groupAverage, maximum) }
                val trend = player.form - player.average
                Text(
                    if (trend >= CLEAR_TREND) {
                        "▲"
                    } else if (trend <= -CLEAR_TREND) {
                        "▼"
                    } else {
                        ""
                    },
                    Modifier.width(14.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (trend > 0) MaterialTheme.extraColors.gain else MaterialTheme.extraColors.loss,
                )
                Text(
                    player.average.oneDecimal(),
                    Modifier.width(58.dp),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                )
            }
        }
        val measurer = rememberTextMeasurer()
        val axisStyle = MaterialTheme.typography.labelSmall.copy(color = colors.onSurfaceVariant)
        // As wide as the charts above it.
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Punkte", Modifier.width(76.dp), style = axisStyle)
            Canvas(Modifier.weight(1f).height(16.dp)) {
                val step = if (maximum <= 24) 5 else 10
                (0..maximum step step).forEach { points ->
                    val label = measurer.measure("$points", axisStyle)
                    drawText(label, topLeft = Offset(xOf(points.toDouble(), maximum) - label.size.width / 2, 0f))
                }
            }
            Text("", Modifier.width(84.dp))
        }
        if (sorted.size > SHOWN_PLAYERS + 1) {
            TextButton(onClick = { showAll = !showAll }) { Text(if (showAll) "Weniger anzeigen" else "Alle ${sorted.size} anzeigen") }
        }
    }
}

private fun DrawScope.xOf(points: Double, maximum: Int): Float {
    val margin = 8.dp.toPx()
    return margin + (size.width - 2 * margin) * (points / maximum).toFloat()
}

private fun DrawScope.spread(player: PlayerStats, color: Color, averageColor: Color, groupAverage: Double, maximum: Int) {
    val middle = size.height / 2
    fun x(points: Double) = xOf(points, maximum)
    drawLine(
        averageColor.copy(alpha = 0.7f),
        // Longer than the row, so that the lines of all players join.
        Offset(x(groupAverage), -4.dp.toPx()),
        Offset(x(groupAverage), size.height + 4.dp.toPx()),
        1.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
    )
    val worst = player.worst ?: return
    val best = player.best ?: return
    drawLine(
        color.copy(alpha = 0.22f),
        Offset(x(worst.points.toDouble()), middle),
        Offset(x(best.points.toDouble()), middle),
        12.dp.toPx(),
        StrokeCap.Round,
    )
    player.matchdays.groupingBy(MatchdayPoints::points).eachCount().forEach { (points, count) ->
        val radius = (2.5f + 1.2f * (count - 1)).coerceAtMost(6f).dp.toPx()
        drawCircle(color.copy(alpha = 0.75f), radius, Offset(x(points.toDouble()), middle))
    }
    val width = 5.dp.toPx()
    val height = 28.dp.toPx()
    drawRoundRect(color, Offset(x(player.average) - width / 2, middle - height / 2), Size(width, height), CornerRadius(width / 2))
}
