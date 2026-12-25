package io.github.cmdjulian.tippkurve.analytics

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.home.HomeState
import io.github.cmdjulian.tippkurve.home.Message
import io.github.cmdjulian.tippkurve.home.Panel
import io.github.cmdjulian.tippkurve.home.isMe
import kotlin.math.roundToInt

@Composable
internal fun AnalyticsTab(state: HomeState) {
    val season = state.seasonOverview
    if (state.seasonFailed) return Message("Die Statistik konnte nicht geladen werden. Zieh zum Aktualisieren.")
    if (season == null) return Message("Statistik wird geladen …")
    val stats = remember(season) { seasonStats(season) }
    if (stats.matchdays.isEmpty()) return Message("Sobald der erste Spieltag gewertet ist, siehst du hier deine Statistik.")
    val me = stats.players.find { state.isMe(it.player.participantId, it.player.name) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (me == null) {
            item {
                Text(
                    "Wähle unter „Tabelle“ deinen Namen, um deine eigenen Werte zu sehen.",
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        } else {
            item { KeyFigures(me, stats) }
        }
        item { CurvePanel(stats, me) }
        if (me != null) item { MatchdayPanel(me) }
        item { AveragePanel(stats, me) }
    }
}

@Composable
private fun KeyFigures(me: PlayerStats, stats: SeasonStats) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Figure("Ø pro Spieltag", me.average.oneDecimal(), "Runde: ${stats.groupAverage.oneDecimal()}", Modifier.weight(1f))
            Figure("Form", me.form.oneDecimal(), "Ø letzte $FORM_MATCHDAYS Spieltage", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Figure("Bester", "${me.best?.points ?: 0}", "${me.best?.matchday}. Spieltag", Modifier.weight(1f))
            Figure("Schwächster", "${me.worst?.points ?: 0}", "${me.worst?.matchday}. Spieltag", Modifier.weight(1f))
            Figure("Tagessiege", "${me.matchdayWins}", "von ${stats.matchdays.size}", Modifier.weight(1f))
        }
    }
}

@Composable
private fun Figure(label: String, value: String, note: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(modifier) {
        Panel {
            Text(label, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, maxLines = 1)
            Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
            Text(note, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1)
        }
    }
}

private const val MAX_COLORED_PLAYERS = 6
internal val playerColors = listOf(
    Color(0xFFFFC857),
    Color(0xFF7EC8E3),
    Color(0xFF7ED99A),
    Color(0xFFC9A2FF),
    Color(0xFFFF9F68),
    Color(0xFFE8D5D0),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CurvePanel(stats: SeasonStats, me: PlayerStats?) {
    val scheme = MaterialTheme.colorScheme
    val others = stats.players.filter { it !== me }
    // In large groups only the leader stands out, everyone else stays in the background.
    val highlighted = if (stats.players.size <= MAX_COLORED_PLAYERS) others else others.take(1)
    val colorOf = highlighted.mapIndexed { index, player -> player to playerColors[index % playerColors.size] }.toMap()
    val background = scheme.onSurfaceVariant.copy(alpha = 0.25f)
    val progress = remember(stats) { Animatable(0f) }
    LaunchedEffect(stats) { progress.animateTo(1f, tween(durationMillis = 1400, easing = FastOutSlowInEasing)) }
    val maximum = stats.players.maxOf { it.cumulative.last() }.coerceAtLeast(1)

    Panel {
        Text("Saisonkurve", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            "Gesammelte Punkte ohne Bonus, höchster Wert: $maximum",
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant,
        )
        Canvas(Modifier.fillMaxWidth().height(220.dp).padding(vertical = 8.dp)) {
            repeat(5) { line ->
                val y = size.height * line / 4
                drawLine(background, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
            }
            fun curve(player: PlayerStats) = Path().apply {
                moveTo(0f, size.height)
                player.cumulative.forEachIndexed { index, points ->
                    val x = size.width * (index + 1) / player.cumulative.size
                    lineTo(x, size.height * (1 - points / maximum.toFloat()))
                }
            }
            fun draw(player: PlayerStats, color: Color, width: Float) =
                drawPath(curve(player), color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
            clipRect(right = size.width * progress.value) {
                others.filter { it !in colorOf }.forEach { draw(it, background, 1.5.dp.toPx()) }
                colorOf.forEach { (player, color) -> draw(player, color, 2.5.dp.toPx()) }
                me?.let { draw(it, scheme.primary, 4.5.dp.toPx()) }
            }
        }
        AxisLabels(stats.matchdays)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            me?.let { LegendEntry(it.player.name, scheme.primary) }
            colorOf.forEach { (player, color) -> LegendEntry(player.player.name, color) }
        }
    }
}

@Composable
private fun LegendEntry(name: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(9.dp).background(color, CircleShape))
        Text(name, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun AxisLabels(matchdays: List<Int>) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("${matchdays.first()}. Spieltag", style = MaterialTheme.typography.labelSmall, color = color)
        Text("${matchdays.last()}. Spieltag", style = MaterialTheme.typography.labelSmall, color = color)
    }
}

@Composable
private fun MatchdayPanel(me: PlayerStats) {
    val colors = MaterialTheme.colorScheme
    val maximum = me.matchdays.maxOf(MatchdayPoints::points).coerceAtLeast(1)
    Panel {
        Text("Deine Punkte pro Spieltag", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            "Gestrichelt: dein Durchschnitt von ${me.average.oneDecimal()}",
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
        )
        Canvas(Modifier.fillMaxWidth().height(140.dp).padding(vertical = 8.dp).clipToBounds()) {
            val slot = size.width / me.matchdays.size
            me.matchdays.forEachIndexed { index, day ->
                val height = size.height * day.points / maximum
                drawRoundRect(
                    color = if (day.points >= me.average) colors.primary else colors.primaryContainer,
                    topLeft = Offset(slot * index + slot * 0.15f, size.height - height),
                    size = Size(slot * 0.7f, height),
                    cornerRadius = CornerRadius(3.dp.toPx()),
                )
            }
            val y = size.height * (1 - (me.average / maximum).toFloat())
            drawLine(
                colors.secondary,
                Offset(0f, y),
                Offset(size.width, y),
                strokeWidth = 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
            )
        }
        AxisLabels(me.matchdays.map(MatchdayPoints::matchday))
    }
}

@Composable
private fun AveragePanel(stats: SeasonStats, me: PlayerStats?) {
    val colors = MaterialTheme.colorScheme
    Panel {
        Text("Durchschnitt im Vergleich", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        stats.players.sortedByDescending(PlayerStats::average).forEach { player ->
            val isMe = player === me
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    player.player.name,
                    Modifier.weight(1f),
                    color = if (isMe) colors.primary else colors.onSurface,
                    fontWeight = if (isMe) FontWeight.Black else FontWeight.Normal,
                    maxLines = 1,
                )
                Text(player.average.oneDecimal(), fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun Double.oneDecimal(): String {
    val tenths = (this * 10).roundToInt()
    return "${tenths / 10},${tenths % 10}"
}
