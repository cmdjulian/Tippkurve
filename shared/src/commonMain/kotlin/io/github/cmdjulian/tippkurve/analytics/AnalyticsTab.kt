package io.github.cmdjulian.tippkurve.analytics

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.extraColors
import io.github.cmdjulian.tippkurve.home.CardGrid
import io.github.cmdjulian.tippkurve.home.HomeState
import io.github.cmdjulian.tippkurve.home.Message
import io.github.cmdjulian.tippkurve.home.Panel
import io.github.cmdjulian.tippkurve.home.cardSpacing
import io.github.cmdjulian.tippkurve.home.isMe
import io.github.cmdjulian.tippkurve.ui.ChartTooltip
import io.github.cmdjulian.tippkurve.ui.HINT_MARK
import io.github.cmdjulian.tippkurve.ui.Hint
import io.github.cmdjulian.tippkurve.ui.axisTicks
import io.github.cmdjulian.tippkurve.ui.chartPointer
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun AnalyticsTab(state: HomeState) {
    val season = state.seasonOverview
    if (state.seasonFailed) return Message("Die Statistik konnte nicht geladen werden. Zieh zum Aktualisieren.")
    if (season == null) return Message("Statistik wird geladen …")
    val stats = remember(season) { seasonStats(season) }
    if (stats.matchdays.isEmpty()) return Message("Sobald der erste Spieltag gewertet ist, siehst du hier deine Statistik.")
    val me = stats.players.find { state.isMe(it.player.participantId, it.player.name) }

    CardGrid(minColumnWidth = 360.dp, maxColumns = 2) {
        if (me == null) {
            fullLine {
                Text(
                    "Wähle unter „Tabelle“ deinen Namen, um deine eigenen Werte zu sehen.",
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        } else {
            fullLine { KeyFigures(me, stats) }
        }
        fullLine { CurvePanel(stats, me) }
        if (me != null) item { MatchdayPanel(me, stats) }
        item { AveragePanel(stats, me) }
    }
}

@Composable
private fun KeyFigures(me: PlayerStats, stats: SeasonStats) {
    val averages: @Composable RowScope.() -> Unit = {
        Figure("Ø pro Spieltag", me.average.oneDecimal(), "Runde: ${stats.groupAverage.oneDecimal()}", "Deine Punkte pro gewertetem Spieltag, ohne Bonus. „Runde“ ist der Schnitt aller Mitspieler.", Modifier.weight(1f))
        Figure("Form", me.form.oneDecimal(), "Ø letzte $FORM_MATCHDAYS Spieltage", "Dein Schnitt der letzten $FORM_MATCHDAYS Spieltage. Liegt er über deinem Gesamtschnitt, läuft es gerade gut.", Modifier.weight(1f))
    }
    val records: @Composable RowScope.() -> Unit = {
        Figure("Bester", "${me.best?.points ?: 0}", "${me.best?.matchday}. Spieltag", "Deine meisten Punkte an einem einzelnen Spieltag.", Modifier.weight(1f))
        Figure("Schwächster", "${me.worst?.points ?: 0}", "${me.worst?.matchday}. Spieltag", "Deine wenigsten Punkte an einem einzelnen Spieltag.", Modifier.weight(1f))
        Figure("Tagessiege", "${me.matchdayWins}", "von ${stats.matchdays.size}", "Spieltage, an denen niemand mehr Punkte hatte als du. Geteilte Siege zählen mit.", Modifier.weight(1f))
    }
    val spacing = Arrangement.spacedBy(cardSpacing)
    BoxWithConstraints {
        if (maxWidth >= 640.dp) {
            Row(horizontalArrangement = spacing) {
                averages()
                records()
            }
        } else {
            Column(verticalArrangement = spacing) {
                Row(horizontalArrangement = spacing, content = averages)
                Row(horizontalArrangement = spacing, content = records)
            }
        }
    }
}

@Composable
private fun Figure(label: String, value: String, note: String, explanation: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Hint(explanation, modifier) {
        Panel {
            Text(label + HINT_MARK, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, maxLines = 1)
            Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
            Text(note, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1)
        }
    }
}

private const val MAX_COLORED_PLAYERS = 6
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CurvePanel(stats: SeasonStats, me: PlayerStats?) {
    val scheme = MaterialTheme.colorScheme
    val others = stats.players.filter { it !== me }
    // In large groups only the leader stands out, everyone else stays in the background.
    val highlighted = if (stats.players.size <= MAX_COLORED_PLAYERS) others else others.take(1)
    val playerColors = MaterialTheme.extraColors.players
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
        var selected by remember(stats) { mutableStateOf<Int?>(null) }
        val measurer = rememberTextMeasurer()
        val labelStyle = MaterialTheme.typography.labelSmall.copy(color = scheme.onSurfaceVariant)
        val density = LocalDensity.current
        var width by remember { mutableIntStateOf(0) }
        val axisWidth = remember(maximum, labelStyle, density) {
            measurer.measure("$maximum", labelStyle).size.width + with(density) { 8.dp.toPx() }
        }
        val count = stats.matchdays.size
        // The curves start at zero, so the first matchday is one step to the right.
        fun xOf(index: Int) = axisWidth + (width - axisWidth) * (index + 1) / count
        fun indexAt(x: Float) = ((x - axisWidth) / (width - axisWidth) * count - 1).roundToInt().coerceIn(0, count - 1)

        Box(
            Modifier.fillMaxWidth().onSizeChanged { width = it.width }.chartPointer(
                onPoint = { selected = indexAt(it) },
                onTap = { x -> selected = indexAt(x).takeIf { it != selected } },
                onExit = { selected = null },
            ),
        ) {
            Canvas(Modifier.fillMaxWidth().height(250.dp).padding(top = 8.dp)) {
                val bottom = size.height - 22.dp.toPx()
                fun y(points: Int) = bottom * (1 - points / maximum.toFloat())
                axisTicks(maximum).forEach { value ->
                    drawLine(background, Offset(axisWidth, y(value)), Offset(size.width, y(value)), strokeWidth = 1.dp.toPx())
                    val label = measurer.measure("$value", labelStyle)
                    drawText(label, topLeft = Offset(axisWidth - 8.dp.toPx() - label.size.width, y(value) - label.size.height / 2))
                }
                matchdayLabels(stats.matchdays, measurer, labelStyle, bottom + 6.dp.toPx(), ::xOf)
                selected?.let {
                    drawLine(scheme.onSurface.copy(alpha = 0.5f), Offset(xOf(it), 0f), Offset(xOf(it), bottom), 1.dp.toPx())
                }
                fun draw(player: PlayerStats, color: Color, width: Float) {
                    val path = Path().apply {
                        moveTo(axisWidth, bottom)
                        player.cumulative.forEachIndexed { index, points -> lineTo(xOf(index), y(points)) }
                    }
                    drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    selected?.takeIf { color != background }?.let {
                        drawCircle(scheme.surfaceVariant, 6.dp.toPx(), Offset(xOf(it), y(player.cumulative[it])))
                        drawCircle(color, 4.dp.toPx(), Offset(xOf(it), y(player.cumulative[it])))
                    }
                }
                // Room for the thick line and the points at the edges.
                clipRect(left = 0f, top = -8.dp.toPx(), right = (size.width + 8.dp.toPx()) * progress.value) {
                    others.filter { it !in colorOf }.forEach { draw(it, background, 1.5.dp.toPx()) }
                    colorOf.forEach { (player, color) -> draw(player, color, 2.5.dp.toPx()) }
                    me?.let { draw(it, scheme.primary, 4.5.dp.toPx()) }
                }
            }
            selected?.let { index ->
                ChartTooltip(xOf(index)) {
                    Text("${stats.matchdays[index]}. Spieltag", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black)
                    (listOfNotNull(me) + colorOf.keys).sortedByDescending { it.cumulative[index] }.forEach { player ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            LegendEntry(player.player.name, colorOf[player] ?: scheme.primary)
                            Text(
                                "${player.cumulative[index]}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Black,
                            )
                            Text(
                                "+${player.matchdays[index].points}",
                                style = MaterialTheme.typography.labelMedium,
                                color = scheme.secondary,
                            )
                        }
                    }
                }
            }
        }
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

/** The numbers of the matchdays, leaving out as many as necessary to keep them readable. */
private fun DrawScope.matchdayLabels(
    matchdays: List<Int>,
    measurer: TextMeasurer,
    style: TextStyle,
    top: Float,
    centerOf: (Int) -> Float,
) {
    var end = Float.NEGATIVE_INFINITY
    matchdays.forEachIndexed { index, matchday ->
        val label = measurer.measure("$matchday.", style)
        val left = (centerOf(index) - label.size.width / 2).coerceAtMost(size.width - label.size.width)
        if (left > end) {
            drawText(label, topLeft = Offset(left, top))
            end = left + label.size.width + 6.dp.toPx()
        }
    }
}

@Composable
private fun MatchdayPanel(me: PlayerStats, stats: SeasonStats) {
    val colors = MaterialTheme.colorScheme
    val maximum = me.matchdays.maxOf(MatchdayPoints::points).coerceAtLeast(1)
    Panel {
        Text("Deine Punkte pro Spieltag", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            "Gestrichelt: dein Durchschnitt von ${me.average.oneDecimal()}",
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
        )
        val weakBar = MaterialTheme.extraColors.weakBar
        var selected by remember(me) { mutableStateOf<Int?>(null) }
        var width by remember { mutableIntStateOf(0) }
        val measurer = rememberTextMeasurer()
        val axisStyle = MaterialTheme.typography.labelSmall.copy(color = colors.onSurfaceVariant)
        val valueStyle = MaterialTheme.typography.labelSmall.copy(color = colors.onSurface, fontWeight = FontWeight.Bold)
        val count = me.matchdays.size
        fun centerOf(index: Int) = width * (index + 0.5f) / count
        fun indexAt(x: Float) = (x / width * count).toInt().coerceIn(0, count - 1)

        Box(
            Modifier.fillMaxWidth().onSizeChanged { width = it.width }.chartPointer(
                onPoint = { selected = indexAt(it) },
                onTap = { x -> selected = indexAt(x).takeIf { it != selected } },
                onExit = { selected = null },
            ),
        ) {
            Canvas(Modifier.fillMaxWidth().height(180.dp).padding(top = 4.dp)) {
                val slot = size.width / count
                val top = 18.dp.toPx() // for the value above the highest bar
                val bottom = size.height - 22.dp.toPx()
                fun y(points: Double) = bottom - (bottom - top) * (points / maximum).toFloat()
                me.matchdays.forEachIndexed { index, day ->
                    val barTop = y(day.points.toDouble())
                    drawRoundRect(
                        color = (if (day.points >= me.average) colors.primary else weakBar)
                            .copy(alpha = if (selected == null || selected == index) 1f else 0.45f),
                        topLeft = Offset(slot * index + slot * 0.15f, barTop),
                        size = Size(slot * 0.7f, bottom - barTop),
                        cornerRadius = CornerRadius(3.dp.toPx()),
                    )
                }
                drawLine(
                    colors.secondary,
                    Offset(0f, y(me.average)),
                    Offset(size.width, y(me.average)),
                    strokeWidth = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
                )
                me.matchdays.forEachIndexed { index, day ->
                    val barTop = y(day.points.toDouble())
                    val value = measurer.measure("${day.points}", valueStyle)
                    if (value.size.width <= slot) {
                        val topLeft = Offset(centerOf(index) - value.size.width / 2, barTop - value.size.height - 2.dp.toPx())
                        // Interrupts the line of the average, which would cross out the number.
                        drawRect(colors.surfaceVariant, topLeft - Offset(3.dp.toPx(), 0f), Size(value.size.width + 6.dp.toPx(), value.size.height.toFloat()))
                        drawText(value, topLeft = topLeft)
                    }
                }
                matchdayLabels(me.matchdays.map(MatchdayPoints::matchday), measurer, axisStyle, bottom + 6.dp.toPx(), ::centerOf)
            }
            selected?.let { index ->
                val day = me.matchdays[index]
                val place = 1 + stats.players.count { it.matchdays[index].points > day.points }
                val difference = day.points - me.average
                ChartTooltip(centerOf(index)) {
                    Text("${day.matchday}. Spieltag", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black)
                    Text(
                        "${day.points} Punkte, Platz $place an diesem Tag",
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Text(
                        "${abs(difference).oneDecimal()} ${if (difference >= 0) "über" else "unter"} deinem Schnitt",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.secondary,
                    )
                }
            }
        }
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
