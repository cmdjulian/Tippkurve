package io.github.cmdjulian.tippkurve.analytics

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import io.github.cmdjulian.tippkurve.bonus.SeasonCurve
import io.github.cmdjulian.tippkurve.bonus.bonusJumps
import io.github.cmdjulian.tippkurve.extraColors
import io.github.cmdjulian.tippkurve.home.CardGrid
import io.github.cmdjulian.tippkurve.home.HomeState
import io.github.cmdjulian.tippkurve.home.Message
import io.github.cmdjulian.tippkurve.home.Panel
import io.github.cmdjulian.tippkurve.home.cardSpacing
import io.github.cmdjulian.tippkurve.home.isMe
import io.github.cmdjulian.tippkurve.kicktipp.BonusTip
import io.github.cmdjulian.tippkurve.kicktipp.MatchdayOverview
import io.github.cmdjulian.tippkurve.ui.ChartTooltip
import io.github.cmdjulian.tippkurve.ui.ChartZoom
import io.github.cmdjulian.tippkurve.ui.HINT_MARK
import io.github.cmdjulian.tippkurve.ui.Hint
import io.github.cmdjulian.tippkurve.ui.ZoomButtons
import io.github.cmdjulian.tippkurve.ui.axisTicks
import io.github.cmdjulian.tippkurve.ui.chartPointer
import io.github.cmdjulian.tippkurve.ui.chartZoom
import io.github.cmdjulian.tippkurve.ui.playerColors
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

@Composable
internal fun AnalyticsTab(state: HomeState, loadMatchday: suspend (Int) -> MatchdayOverview, onOpenMatchday: (Int) -> Unit) {
    val season = state.seasonOverview
    if (state.seasonFailed) return Message("Die Statistik konnte nicht geladen werden. Zieh zum Aktualisieren.")
    if (season == null) return Message("Statistik wird geladen …")
    val stats = remember(season, state.overview?.matchdayNames) { seasonStats(season, state.matchdayNames) }
    if (stats.matchdays.isEmpty()) return Message("Sobald der erste Spieltag gewertet ist, siehst du hier deine Statistik.")
    val me = stats.players.find { state.isMe(it.player.participantId, it.player.name) }

    val curve = remember(stats, state.bonus, state.bonusMatchdays, state.leagueTable, state.overview) {
        val trends = if (state.season == null) state.bonusTrends.values else emptyList()
        val forecast = stats.players.associate { stat ->
            stat.player.participantId to trends.sumOf { it.points(stat.player.participantId) ?: 0 }
        }
        SeasonCurve(
            stats = stats,
            jumps = bonusJumps(stats, state.bonus.orEmpty().mapNotNull(BonusTip::question), state.bonusMatchdays),
            forecast = forecast.takeIf { points -> points.values.any { it > 0 } },
        )
    }

    val colors = playerColors(stats.players.map { it.player.participantId }, me?.player?.participantId)
    var details by remember(stats) { mutableStateOf<FigureDetails?>(null) }
    details?.let { MatchdaysSheet(it, state, stats, loadMatchday, onOpenMatchday) { details = null } }

    CardGrid(minColumnWidth = 360.dp, maxColumns = 2) {
        if (me == null) {
            fullLine {
                Text(
                    "Wähle unter „Tabelle“ deinen Namen, um deine eigenen Werte zu sehen.",
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        } else {
            fullLine { KeyFigures(me, stats) { details = it } }
        }
        fullLine { CurvePanel(curve, me, colors) }
        if (me != null) item { MatchdayPanel(me, stats) }
        item { AveragePanel(stats, me, colors) }
    }
}

@Composable
private fun KeyFigures(me: PlayerStats, stats: SeasonStats, onOpen: (FigureDetails) -> Unit) {
    val latestFirst = me.matchdays.asReversed()
    val averages: @Composable RowScope.() -> Unit = {
        Figure(
            "Ø pro Spieltag",
            me.average.oneDecimal(),
            "Runde: ${stats.groupAverage.oneDecimal()}",
            "Deine Punkte pro gewertetem Spieltag, ohne Bonus. „Runde“ ist der Schnitt aller Mitspieler.",
            latestFirst,
            onOpen,
        )
        Figure(
            "Form",
            me.form.oneDecimal(),
            "Ø letzte $FORM_MATCHDAYS Spieltage",
            "Dein Schnitt der letzten $FORM_MATCHDAYS Spieltage. Liegt er über deinem Gesamtschnitt, läuft es gerade gut.",
            latestFirst.take(FORM_MATCHDAYS),
            onOpen,
        )
    }
    val records: @Composable RowScope.() -> Unit = {
        Figure(
            "Bester",
            "${me.best?.points ?: 0}",
            me.best?.let { stats.names.of(it.matchday) }.orEmpty(),
            "Deine meisten Punkte an einem einzelnen Spieltag.",
            me.matchdays.sortedByDescending(MatchdayPoints::points).take(LISTED_RECORDS),
            onOpen,
            title = "Deine besten Spieltage",
            openFirst = true,
        )
        Figure(
            "Schwächster",
            "${me.worst?.points ?: 0}",
            me.worst?.let { stats.names.of(it.matchday) }.orEmpty(),
            "Deine wenigsten Punkte an einem einzelnen Spieltag.",
            me.matchdays.sortedBy(MatchdayPoints::points).take(LISTED_RECORDS),
            onOpen,
            title = "Deine schwächsten Spieltage",
            openFirst = true,
        )
        Figure(
            "Tagessiege",
            "${me.matchdayWins}",
            "von ${stats.matchdays.size}",
            "Spieltage, an denen niemand mehr Punkte hatte als du. Geteilte Siege zählen mit.",
            me.wins.asReversed(),
            onOpen,
        )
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

/** A click shows the matchdays behind the number. */
@Composable
private fun RowScope.Figure(
    label: String,
    value: String,
    note: String,
    explanation: String,
    days: List<MatchdayPoints>,
    onOpen: (FigureDetails) -> Unit,
    title: String = label,
    openFirst: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Hint(explanation, Modifier.weight(1f), onClick = { onOpen(FigureDetails(title, explanation, days, openFirst)) }) {
        Panel {
            Text(label + HINT_MARK, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, maxLines = 1)
            Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
            Text(note, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1)
        }
    }
}

private const val LISTED_RECORDS = 5
private const val MAX_LISTED_QUESTIONS = 4

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CurvePanel(curve: SeasonCurve, me: PlayerStats?, playerColors: Map<String, Color>) {
    val stats = curve.stats
    val scheme = MaterialTheme.colorScheme
    val others = stats.players.filter { it !== me }
    // In large groups only the leader stands out, everyone else stays in the background.
    val colorOf = others.mapNotNull { player -> playerColors[player.player.participantId]?.let { player to it } }.toMap()
    val background = scheme.onSurfaceVariant.copy(alpha = 0.25f)
    val maximum = curve.maximum

    Panel {
        val zoom = remember(stats.matchdays) { ChartZoom() }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Saisonkurve", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            ZoomButtons(zoom)
        }
        Text(
            if (curve.forecast != null) {
                "Gesammelte Punkte mit Bonus, gestrichelt die Prognose für offene Bonusfragen"
            } else {
                "Gesammelte Punkte mit Bonus"
            },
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
        val count = stats.matchdays.size + if (curve.forecast != null) 1 else 0

        // The curves start at zero, so the first matchday is one step to the right.
        fun xOf(index: Int) = axisWidth + (width - axisWidth) * zoom.toView((index + 1f) / count)
        fun indexAt(x: Float) = (zoom.toChart((x - axisWidth) / (width - axisWidth)) * count - 1).roundToInt().coerceIn(0, count - 1)
        // Zoomed in, the height fits what is visible, but not the many gray curves in the background.
        val visible = ((zoom.start * count).toInt() - 1..ceil(zoom.end * count).toInt() - 1).filter { it in 0..<count }
        val compared = (listOfNotNull(me) + colorOf.keys).ifEmpty { stats.players }
        val highest = if (zoom.isZoomed) compared.maxOf { player -> visible.maxOf { curve.at(player, it) } }.coerceAtLeast(1) else maximum
        val lowest = when {
            !zoom.isZoomed || zoom.start * count < 1 -> 0
            else -> compared.minOf { player -> visible.minOf { curve.at(player, it) } }.coerceIn(0, highest - 1)
        }
        val top by animateFloatAsState(highest.toFloat())
        val base by animateFloatAsState(lowest.toFloat())

        Box(
            Modifier.fillMaxWidth().onSizeChanged { width = it.width }.chartPointer(
                onPoint = { selected = indexAt(it) },
                onTap = { x -> selected = indexAt(x).takeIf { it != selected } },
                onExit = { selected = null },
            ).chartZoom(zoom, inset = axisWidth),
        ) {
            Canvas(Modifier.fillMaxWidth().height(250.dp).padding(top = 8.dp)) {
                val bottom = size.height - 22.dp.toPx()
                fun y(points: Int) = bottom * (1 - (points - base) / (top - base))
                fun isVisible(index: Int) = xOf(index) in axisWidth - 1..size.width + 1
                axisTicks(highest, lowest).forEach { value ->
                    drawLine(background, Offset(axisWidth, y(value)), Offset(size.width, y(value)), strokeWidth = 1.dp.toPx())
                    val label = measurer.measure("$value", labelStyle)
                    drawText(label, topLeft = Offset(axisWidth - 8.dp.toPx() - label.size.width, y(value) - label.size.height / 2))
                }
                axisLabels(stats.matchdays.map(stats.names::short), measurer, labelStyle, bottom + 6.dp.toPx(), ::xOf, axisWidth)
                selected?.takeIf(::isVisible)?.let {
                    drawLine(scheme.onSurface.copy(alpha = 0.5f), Offset(xOf(it), 0f), Offset(xOf(it), bottom), 1.dp.toPx())
                }
                fun marker(index: Int, text: String, color: Color, dashed: Boolean) {
                    val dashes = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())).takeIf { dashed }
                    drawLine(color, Offset(xOf(index), 0f), Offset(xOf(index), bottom), 1.5.dp.toPx(), pathEffect = dashes)
                    // At the bottom, where the curves have long gone up.
                    val label = measurer.measure(text, labelStyle.copy(color = color, fontWeight = FontWeight.Bold))
                    val gap = 5.dp.toPx()
                    val fits = xOf(index) + gap + label.size.width <= size.width
                    val left = if (fits) xOf(index) + gap else xOf(index) - gap - label.size.width
                    drawText(label, topLeft = Offset(left, bottom - label.size.height - (if (dashed) 4 else 20).dp.toPx()))
                }
                curve.jumps.filter { isVisible(it.index) }.forEach { marker(it.index, "Bonus", scheme.secondary, dashed = true) }
                if (curve.forecast != null && isVisible(curve.lastIndex)) marker(curve.lastIndex, "Heute", scheme.onSurface, dashed = false)

                fun draw(player: PlayerStats, color: Color, width: Float) {
                    val path = Path().apply {
                        moveTo(axisWidth + (size.width - axisWidth) * zoom.toView(0f), y(0))
                        stats.matchdays.indices.forEach { index ->
                            lineTo(xOf(index), y(curve.before(player, index)))
                            lineTo(xOf(index), y(curve.at(player, index)))
                        }
                    }
                    drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    if (curve.forecast != null) {
                        val last = curve.lastIndex
                        drawLine(
                            color,
                            Offset(xOf(last), y(curve.at(player, last))),
                            Offset(xOf(last + 1), y(curve.at(player, last + 1))),
                            width,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
                        )
                    }
                    selected?.takeIf { color != background }?.let {
                        drawCircle(scheme.surfaceVariant, 6.dp.toPx(), Offset(xOf(it), y(curve.at(player, it))))
                        drawCircle(color, 4.dp.toPx(), Offset(xOf(it), y(curve.at(player, it))))
                    }
                }
                val edge = 7.dp.toPx() // for the circles of the first and last matchday
                clipRect(
                    left = if (zoom.isZoomed) axisWidth else 0f,
                    top = -edge,
                    right = size.width + if (zoom.isZoomed) 0f else edge,
                    bottom = bottom + 3.dp.toPx(),
                ) {
                    others.filter { it !in colorOf }.forEach { draw(it, background, 1.5.dp.toPx()) }
                    colorOf.forEach { (player, color) -> draw(player, color, 2.5.dp.toPx()) }
                    me?.let { draw(it, scheme.primary, 4.5.dp.toPx()) }
                }
            }
            selected?.takeIf { xOf(it) in axisWidth - 1..width + 1f }?.let { index ->
                ChartTooltip(xOf(index)) {
                    Text(
                        stats.matchdays.getOrNull(index)?.let(stats.names::of) ?: "Prognose mit offenen Bonusfragen",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Black,
                    )
                    (listOfNotNull(me) + colorOf.keys).sortedByDescending { curve.at(it, index) }.forEach { player ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            LegendEntry(player.player.name, colorOf[player] ?: scheme.primary)
                            Text(
                                "${curve.at(player, index)}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Black,
                            )
                            Text(
                                "+${curve.at(player, index) - if (index == 0) 0 else curve.at(player, index - 1)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = scheme.secondary,
                            )
                        }
                    }
                    curve.jumps.find { it.index == index }?.let { jump ->
                        jump.titles.take(MAX_LISTED_QUESTIONS).forEach {
                            Text("Bonus: $it", Modifier.widthIn(max = 220.dp), style = MaterialTheme.typography.labelSmall, color = scheme.secondary)
                        }
                        val more = jump.titles.size - MAX_LISTED_QUESTIONS
                        if (more > 0) Text("und $more weitere", style = MaterialTheme.typography.labelSmall, color = scheme.secondary)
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

/** The labels of the matchdays, leaving out as many as necessary to keep them readable. */
private fun DrawScope.axisLabels(labels: List<String>, measurer: TextMeasurer, style: TextStyle, top: Float, centerOf: (Int) -> Float, from: Float = 0f) {
    var end = Float.NEGATIVE_INFINITY
    labels.forEachIndexed { index, text ->
        if (centerOf(index) !in from - 1..size.width + 1) return@forEachIndexed
        val label = measurer.measure(text, style)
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
                axisLabels(me.matchdays.map { stats.names.short(it.matchday) }, measurer, axisStyle, bottom + 6.dp.toPx(), ::centerOf)
            }
            selected?.let { index ->
                val day = me.matchdays[index]
                val place = 1 + stats.players.count { it.matchdays[index].points > day.points }
                val difference = day.points - me.average
                ChartTooltip(centerOf(index)) {
                    Text(stats.names.of(day.matchday), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black)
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

internal fun Double.oneDecimal(): String {
    val tenths = (this * 10).roundToInt()
    return "${tenths / 10},${tenths % 10}"
}
