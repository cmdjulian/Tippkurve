package io.github.cmdjulian.tippkurve.analytics

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.home.BottomSheet
import io.github.cmdjulian.tippkurve.home.HomeState
import io.github.cmdjulian.tippkurve.home.isMe
import io.github.cmdjulian.tippkurve.home.pointsText
import io.github.cmdjulian.tippkurve.kicktipp.MatchdayOverview
import io.github.cmdjulian.tippkurve.ui.ActionIcon
import io.github.cmdjulian.tippkurve.ui.AppIcon
import io.github.cmdjulian.tippkurve.ui.Chevron
import io.github.cmdjulian.tippkurve.ui.ChevronDirection
import io.github.cmdjulian.tippkurve.ui.PositionMark
import kotlinx.coroutines.CancellationException

/** The matchdays behind a key figure. [openFirst] shows the details of the first one right away. */
internal class FigureDetails(val title: String, val explanation: String, val days: List<MatchdayPoints>, val openFirst: Boolean = false)

private const val SHOWN_PLAYERS = 5

@Composable
internal fun MatchdaysSheet(
    details: FigureDetails,
    state: HomeState,
    stats: SeasonStats,
    load: suspend (Int) -> MatchdayOverview,
    onOpenMatchday: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var opened by remember(details) { mutableStateOf(details.days.firstOrNull()?.matchday?.takeIf { details.openFirst }) }
    val loaded = remember(details) { mutableStateMapOf<Int, Result<MatchdayOverview>>() }
    LaunchedEffect(opened) {
        val matchday = opened?.takeIf { loaded[it]?.isSuccess != true } ?: return@LaunchedEffect
        loaded -= matchday
        loaded[matchday] = try {
            Result.success(load(matchday))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    BottomSheet(details.title, details.explanation, onDismiss) {
        if (details.days.isEmpty()) {
            item { Text("Bisher noch keiner.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        items(details.days, key = MatchdayPoints::matchday) { day ->
            val isOpen = day.matchday == opened
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surface),
            ) {
                DayLine(day, stats, isOpen) { opened = day.matchday.takeIf { !isOpen } }
                if (isOpen) {
                    Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        DayRanking(day.matchday, state, stats)
                        HorizontalDivider(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f))
                        DayMatches(loaded[day.matchday], state)
                        ActionIcon(AppIcon.Open, "Spieltag öffnen", Modifier.align(Alignment.End)) { onOpenMatchday(day.matchday) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayLine(day: MatchdayPoints, stats: SeasonStats, isOpen: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val all = stats.pointsOn(day.matchday)
    val place = 1 + all.count { (_, points) -> points > day.points }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PositionMark(place, colors.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(stats.names.of(day.matchday), fontWeight = FontWeight.Bold)
            Text(
                "Schnitt der Runde: ${all.map { it.second }.average().oneDecimal()}",
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
        }
        Text("${day.points}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
        Chevron(if (isOpen) ChevronDirection.Up else ChevronDirection.Down, colors.primary, size = 16.dp)
    }
}

/** The best players of the day, and the user in any case. */
@Composable
private fun DayRanking(matchday: Int, state: HomeState, stats: SeasonStats) {
    val colors = MaterialTheme.colorScheme
    val all = stats.pointsOn(matchday)
    all.filterIndexed { index, (player, _) -> index < SHOWN_PLAYERS || state.isMe(player.participantId, player.name) }
        .forEach { (player, points) ->
            val isMe = state.isMe(player.participantId, player.name)
            Row(Modifier.fillMaxWidth()) {
                Text(
                    "${1 + all.count { it.second > points }}. ${player.name}",
                    Modifier.weight(1f),
                    color = if (isMe) colors.primary else colors.onSurface,
                    fontWeight = if (isMe) FontWeight.Black else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text("$points", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
            }
        }
}

@Composable
private fun DayMatches(result: Result<MatchdayOverview>?, state: HomeState) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodyMedium
    val overview = result?.getOrNull()
    if (overview == null) {
        val text = if (result == null) "Spiele werden geladen …" else "Die Spiele sind gerade nicht verfügbar."
        return Text(text, color = colors.onSurfaceVariant, style = style)
    }
    val tips = overview.ranking.find { state.isMe(it.participantId, it.name) }?.tips.orEmpty()

    @Composable
    fun Line(match: String, score: String, tip: String, points: String, isHeader: Boolean = false) {
        val lineStyle = if (isHeader) MaterialTheme.typography.labelMedium else style
        val muted = colors.onSurfaceVariant
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(match, Modifier.weight(1f), if (isHeader) muted else colors.onSurface, style = lineStyle)
            Text(
                score,
                Modifier.width(60.dp),
                if (isHeader) muted else colors.onSurface,
                style = lineStyle,
                textAlign = TextAlign.End,
                fontWeight = FontWeight.Bold,
            )
            Text(tip, Modifier.width(44.dp), muted, style = lineStyle, textAlign = TextAlign.End)
            Text(
                points,
                Modifier.width(52.dp),
                if (points.startsWith("+")) colors.secondary else muted,
                style = lineStyle,
                textAlign = TextAlign.End,
                fontWeight = FontWeight.Bold,
            )
        }
    }
    Line("Spiel", "Ergebnis", "Tipp", "Punkte", isHeader = true)
    overview.matches.forEachIndexed { index, match ->
        val tip = tips.getOrNull(index)
        Line(
            "${match.home} – ${match.away}",
            match.score?.toString() ?: "–",
            tip?.tip?.toString() ?: "–",
            pointsText(tip?.points.takeIf { match.score != null }),
        )
    }
}
