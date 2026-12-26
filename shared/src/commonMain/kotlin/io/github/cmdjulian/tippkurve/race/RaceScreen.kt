package io.github.cmdjulian.tippkurve.race

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.cmdjulian.tippkurve.extraColors
import io.github.cmdjulian.tippkurve.home.HomeState
import io.github.cmdjulian.tippkurve.home.Panel
import io.github.cmdjulian.tippkurve.home.cardSpacing
import io.github.cmdjulian.tippkurve.home.isMe
import io.github.cmdjulian.tippkurve.home.twoColumnBreakpoint
import io.github.cmdjulian.tippkurve.kicktipp.MatchdayOverview
import io.github.cmdjulian.tippkurve.ui.ActionIcon
import io.github.cmdjulian.tippkurve.ui.AppIcon
import io.github.cmdjulian.tippkurve.ui.ChartZoom
import io.github.cmdjulian.tippkurve.ui.KeyboardScroll
import io.github.cmdjulian.tippkurve.ui.LocalKeyboardScroll
import io.github.cmdjulian.tippkurve.ui.MAX_COLORED_PLAYERS
import io.github.cmdjulian.tippkurve.ui.PositionMark
import io.github.cmdjulian.tippkurve.ui.ZoomButtons
import io.github.cmdjulian.tippkurve.ui.chartPointer
import io.github.cmdjulian.tippkurve.ui.chartZoom
import io.github.cmdjulian.tippkurve.ui.digitIndex
import io.github.cmdjulian.tippkurve.ui.footballerBackground
import io.github.cmdjulian.tippkurve.ui.fullScreenDialog
import io.github.cmdjulian.tippkurve.ui.isShortcut
import io.github.cmdjulian.tippkurve.ui.keyNavigation
import io.github.cmdjulian.tippkurve.ui.rememberKeyboardListState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class RaceMode(val title: String, val explanation: String) {
    Minute("Spielminute", "Alle Spiele übereinandergelegt: So stünde es, wenn überall in dieser Minute Schluss wäre."),
    Time("Verlauf", "Der Spieltag, wie er wirklich ablief, vom ersten Anpfiff bis zum letzten Abpfiff."),
    Season("Saison", "Alle Spieltage zusammen: So stünde es, wenn jedes Spiel in dieser Minute geendet hätte. Gewertete Bonuspunkte zählen immer mit."),
}

private const val LIVE_REFRESH_MILLIS = 60_000L

/** Shows how everybody's points moved with every goal of the matchday. */
@Composable
internal fun RaceScreen(state: HomeState, overview: MatchdayOverview, loader: RaceLoader, onDismiss: () -> Unit) {
    val community = state.community ?: return
    var mode by remember { mutableStateOf(RaceMode.Minute) }
    var day by remember { mutableStateOf<RaceMatchday?>(null) }
    var seasonDays by remember { mutableStateOf<List<RaceMatchday>?>(null) }
    var loadedMatchdays by remember { mutableStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }
    val matchdays = remember(state.seasonOverview) {
        state.seasonOverview?.players?.flatMap { it.pointsByMatchday.keys }?.distinct()?.sorted()
            ?: (1..overview.matchday).toList()
    }

    LaunchedEffect(attempt) {
        failed = !attempt { day = loader.matchday(community.slug, state.season, overview) }
        while (state.season == null && day?.matches?.any { !it.finished } == true) {
            delay(LIVE_REFRESH_MILLIS)
            // A failed update keeps the last curve, the next one follows in a minute.
            attempt { day = loader.liveMatchday(community.slug, overview.matchday) }
        }
    }
    LaunchedEffect(mode, attempt) {
        if (mode == RaceMode.Season && seasonDays == null) {
            failed = !attempt { seasonDays = loader.season(community.slug, state.season, matchdays) { loadedMatchdays = it } }
        }
    }
    val race = remember(mode, day, seasonDays, state.seasonOverview) {
        when (mode) {
            RaceMode.Minute -> day?.let(::minuteRace)

            RaceMode.Time -> day?.let(::timeRace)

            RaceMode.Season -> seasonDays?.let { days ->
                seasonRace(days, state.seasonOverview?.players.orEmpty().associate { it.participantId to it.totalPoints })
            }
        }
    }
    val zoom = remember(mode) { ChartZoom() }
    val loaded = if (mode == RaceMode.Season) seasonDays != null else day != null

    Dialog(onDismissRequest = onDismiss, properties = fullScreenDialog()) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            val scroll = remember { KeyboardScroll() }
            val keys = Modifier.keyNavigation(scroll) { event ->
                val chosenMode = event.digitIndex?.takeIf { event.isShortcut }?.let(RaceMode.entries::getOrNull)
                when {
                    event.key == Key.Escape -> onDismiss()
                    chosenMode != null -> mode = chosenMode
                    else -> return@keyNavigation zoom.onKey(event)
                }
                true
            }
            Column(keys.fillMaxSize().footballerBackground().safeDrawingPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 4.dp, end = 20.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ActionIcon(AppIcon.Back, "Zurück", onClick = onDismiss)
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Punktekurve", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                            if (race?.live == true) LiveBadge()
                        }
                        Text(
                            if (mode == RaceMode.Season) state.season?.name ?: "Aktuelle Saison" else overview.label,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(Modifier.padding(horizontal = cardSpacing), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RaceMode.entries.forEach {
                        FilterChip(
                            selected = it == mode,
                            onClick = { mode = it },
                            label = { Text(it.title) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                }
                when {
                    race != null -> CompositionLocalProvider(LocalKeyboardScroll provides scroll) {
                        RaceContent(race, mode, zoom, me = race.players.indexOfFirst { state.isMe(it.id, it.name) })
                    }

                    failed && !loaded -> Notice("Die Kurve konnte nicht geladen werden.") { attempt++ }

                    !loaded && mode == RaceMode.Season -> Notice("Spieltag ${loadedMatchdays + 1} von ${matchdays.size} wird geladen …")

                    !loaded -> Notice("Tore werden geladen …")

                    else -> Notice("Für diese Spiele gibt es keine Torminuten, oder die Punkteregel eurer Runde lässt sich nicht nachrechnen.")
                }
            }
        }
    }
}

private suspend fun attempt(block: suspend () -> Unit): Boolean = try {
    block()
    true
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    false
}

@Composable
internal fun LiveBadge() {
    Text(
        "LIVE",
        Modifier.background(MaterialTheme.colorScheme.primary, CircleShape).padding(horizontal = 10.dp, vertical = 2.dp),
        color = MaterialTheme.colorScheme.onPrimary,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Black,
    )
}

@Composable
private fun Notice(text: String, onRetry: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, textAlign = TextAlign.Center)
        if (onRetry != null) ActionIcon(AppIcon.Refresh, "Erneut versuchen", onClick = onRetry)
    }
}

private const val MAX_LISTED_PLAYERS = 10
private const val SWEEP_MILLIS = 3500

@Composable
private fun RaceContent(race: Race, mode: RaceMode, zoom: ChartZoom, me: Int) {
    val scheme = MaterialTheme.colorScheme
    val insights = remember(race) { insights(race) }
    val scope = rememberCoroutineScope()
    // Opens with the result, only the play button moves the cursor by itself.
    val cursor = remember(mode) { Animatable(race.axisEnd) }
    var playing by remember(mode) { mutableStateOf<Job?>(null) }
    var axisEnd by remember(mode) { mutableStateOf(race.axisEnd) }
    LaunchedEffect(race.axisEnd) {
        // A live update makes the curve longer.
        if (cursor.value >= axisEnd) cursor.snapTo(race.axisEnd)
        axisEnd = race.axisEnd
    }
    suspend fun moveTo(x: Float, millis: Int, easing: Easing = FastOutSlowInEasing) {
        cursor.animateTo(x, tween(millis, easing = easing)) { zoom.reveal(value / race.axisEnd) }
    }

    fun togglePlaying() {
        playing?.let { return it.cancel() }
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                if (cursor.value >= race.axisEnd) cursor.snapTo(0f)
                val remaining = 1 - cursor.value / race.axisEnd
                moveTo(race.axisEnd, (SWEEP_MILLIS * remaining).toInt(), LinearEasing)
            } finally {
                playing = null
            }
        }
        playing = job
        job.start()
    }

    val playerColors = MaterialTheme.extraColors.players
    val colors = remember(race, me, scheme) {
        val finals = race.steps.last().points
        val others = race.players.indices.filter { it != me }
        val highlighted = if (race.players.size <= MAX_COLORED_PLAYERS) {
            others
        } else {
            // In large groups only the winner and the highest peak stand out.
            listOf(finals.indexOf(finals.max()), insights.peaks.indexOf(insights.peaks.max())).distinct().filter { it != me }
        }
        // Sorted, so that everybody keeps their color in all three views.
        highlighted.sortedBy { race.players[it].id }.mapIndexed { index, player -> player to playerColors[index % playerColors.size] }.toMap() +
            (if (me >= 0) mapOf(me to scheme.primary) else emptyMap())
    }
    val step = race.stepAt(cursor.value)
    val order = step.points.indices.sortedByDescending { step.points[it] }
    val listed = order.filterIndexed { index, player -> index < MAX_LISTED_PLAYERS || player == me }

    fun LazyListScope.chart(chartHeight: Dp) {
        item {
            Panel {
                Text(mode.explanation, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(step.label, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                    ZoomButtons(zoom, hasKeys = true)
                    if (playing == null) {
                        ActionIcon(AppIcon.Play, "Abspielen", onClick = ::togglePlaying)
                    } else {
                        ActionIcon(AppIcon.Pause, "Anhalten", onClick = ::togglePlaying)
                    }
                }
                RaceChart(race, colors, me, cursor.value, zoom, chartHeight) { x -> scope.launch { cursor.snapTo(x.coerceIn(0f, race.axisEnd)) } }
                Text(
                    "Fahre mit der Maus über die Kurve oder wische darüber, um jeden Zwischenstand zu sehen. Mit zwei Fingern oder der Lupe zoomst du hinein.",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
                listed.forEach { player ->
                    Standing(race, step, player, isMe = player == me, color = colors[player] ?: scheme.onSurfaceVariant)
                }
            }
        }
    }

    fun LazyListScope.details() {
        item { InsightPanel(race, insights, mode, me) { x -> scope.launch { moveTo(x, 400) } } }
        if (race.untimed.isNotEmpty()) {
            item {
                Text(
                    if (race.untimed.size > 3) {
                        "${race.untimed.size} Spiele haben keine vollständigen Tordaten und zählen nur mit ihren Endpunkten."
                    } else {
                        "Ohne vollständige Tordaten, zählt nur mit den Endpunkten: ${race.untimed.joinToString()}"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        val goals = race.steps.zipWithNext().filter { (_, next) -> next.events.isNotEmpty() }
        if (goals.isNotEmpty()) {
            item { Text("Tore und was sie bewegt haben", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            items(goals) { (before, goal) ->
                GoalPanel(race, before, goal, me) { scope.launch { moveTo(goal.x, 400) } }
            }
        }
        item {
            Text(
                "Tordaten: OpenLigaDB.de, von Freiwilligen gepflegt",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= twoColumnBreakpoint) {
            // The standings below the chart should stay visible while scrubbing.
            val chartHeight = (maxHeight - 250.dp - 32.dp * listed.size).coerceIn(260.dp, 560.dp)
            Row {
                RaceColumn(Modifier.weight(3f), rememberLazyListState()) { chart(chartHeight) }
                RaceColumn(Modifier.weight(2f), start = 0.dp) { details() }
            }
        } else {
            RaceColumn(Modifier) {
                chart(260.dp)
                details()
            }
        }
    }
}

@Composable
private fun RaceColumn(modifier: Modifier, state: LazyListState = rememberKeyboardListState(), start: Dp = cardSpacing, content: LazyListScope.() -> Unit) {
    LazyColumn(
        modifier.fillMaxSize(),
        state = state,
        contentPadding = PaddingValues(start = start, end = cardSpacing, top = cardSpacing, bottom = cardSpacing),
        verticalArrangement = Arrangement.spacedBy(cardSpacing),
        content = content,
    )
}

@Composable
private fun Standing(race: Race, step: RaceStep, player: Int, isMe: Boolean, color: Color) {
    val scheme = MaterialTheme.colorScheme
    val points = step.points[player]
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(34.dp)) { PositionMark(1 + step.points.count { it > points }, scheme.onSurfaceVariant) }
        Box(Modifier.size(9.dp).background(color, CircleShape))
        Text(
            race.players[player].name,
            Modifier.weight(1f).padding(start = 8.dp),
            color = if (isMe) scheme.primary else scheme.onSurface,
            fontWeight = if (isMe) FontWeight.Black else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val bonus = race.bonus?.get(player) ?: 0
        val note = listOfNotNull(
            step.wins?.let { if (it[player] == 1) "1 Tagessieg" else "${it[player]} Tagessiege" },
            "$bonus Bonus".takeIf { bonus > 0 },
        )
        if (note.isNotEmpty()) {
            Text(note.joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
        }
        Text("$points", Modifier.width(52.dp), fontWeight = FontWeight.Black, textAlign = TextAlign.End)
    }
}

private fun signed(change: Int) = if (change > 0) {
    "▲ +$change"
} else if (change < 0) {
    "▼ −${-change}"
} else {
    "±0"
}

@Composable
private fun changeColor(change: Int) = when {
    change > 0 -> MaterialTheme.extraColors.gain
    change < 0 -> MaterialTheme.extraColors.loss
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun GoalPanel(race: Race, before: RaceStep, goal: RaceStep, me: Int, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val changes = goal.points.zip(before.points) { now, then -> now - then }
    Panel(Modifier.clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth()) {
            Text(goal.label, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            if (me >= 0) Text(signed(changes[me]), color = changeColor(changes[me]), fontWeight = FontWeight.Black)
        }
        goal.events.forEach { Text(it, fontWeight = FontWeight.SemiBold) }
        val others = race.players.indices.filter { it != me && changes[it] != 0 }
        if (race.players.size <= MAX_COLORED_PLAYERS && others.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                others.forEach {
                    Text("${race.players[it].name} ${signed(changes[it])}", style = MaterialTheme.typography.labelMedium, color = changeColor(changes[it]))
                }
            }
        }
    }
}

@Composable
private fun InsightPanel(race: Race, insights: RaceInsights, mode: RaceMode, me: Int, onShow: (Float) -> Unit) {
    val finals = race.steps.last().points
    val highest = insights.peaks.max()
    val names = { players: List<Int> -> players.joinToString(" und ") { if (it == me) "dir" else race.players[it].name } }
    Panel {
        Text("Was wäre, wenn", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (me >= 0) {
            val (best, lead) = insights.bestMoments[me]
            Insight(
                title = when {
                    lead > 0 -> "Dein bester Moment: ${best.label}"
                    lead == 0 -> "Gleichauf vorn: ${best.label}"
                    else -> "Am nächsten dran: ${best.label}"
                },
                text = when {
                    lead > 0 -> "Da lagst du ${pointsOf(lead)} vor allen anderen."
                    lead == 0 -> "Da hattest du ${pointsOf(best.points[me])}, niemand hatte mehr."
                    else -> "Da hattest du ${pointsOf(-lead)} Rückstand auf Platz 1."
                },
            ) { onShow(best.x) }
            race.leads?.let { leads ->
                val others = race.players.indices.filter { it != me }.sortedByDescending { leads.led[it] }.take(3)
                Insight(
                    title = "An ${leads.led[me]} von ${leads.matchdays} Spieltagen allein vorn",
                    text = "So oft gab es eine Minute, in der ein Abpfiff dich zum alleinigen Tagessieger gemacht hätte. " +
                        "Zum Vergleich: ${others.joinToString { "${race.players[it].name} ${leads.led[it]}" }}.",
                )
            }
            if (best.wins != null) {
                val most = race.decisiveSteps.maxBy { it.wins?.get(me) ?: 0 }
                Insight(
                    title = "Meiste Tagessiege ab der Halbzeit: ${most.label}",
                    text = "${most.wins?.get(me)} hättest du da geholt, am Ende " +
                        if (most.wins?.get(me) == race.steps.last().wins?.get(me)) "sind es genauso viele." else "waren es ${race.steps.last().wins?.get(me)}.",
                ) { onShow(most.x) }
            }
            val peak = insights.peaks[me]
            Insight(
                title = "Dein Höchststand: ${pointsOf(peak)}",
                text = "${insights.peakSteps[me].label}. " + when {
                    peak > finals[me] -> "Bis zum Schluss sind davon ${peak - finals[me]} verloren gegangen."
                    else -> "Den hast du bis zum Schluss gehalten."
                },
            ) { onShow(insights.peakSteps[me].x) }
            Insight(
                title = "${(insights.leadShare[me] * 100).roundToInt()} % der Zeit vorn",
                text = if (me in winners(race.finalPoints)) "Und am Ende auch." else "Am Ende ging der Sieg an ${names(winners(race.finalPoints))}.",
            )
        }
        if (me < 0 || insights.peaks[me] < highest || insights.peaks.count { it == highest } > 1) {
            val owners = winners(insights.peaks)
            Insight(
                title = "Höchster Stand der Runde: ${pointsOf(highest)}",
                text = "Erreicht von ${names(owners)}" +
                    if (mode == RaceMode.Season) "." else ", zuerst: ${owners.map { insights.peakSteps[it] }.minBy(RaceStep::x).label}.",
            )
        }
    }
}

private fun pointsOf(points: Int) = if (points == 1) "1 Punkt" else "$points Punkte"

private fun winners(points: List<Int>): List<Int> = points.indices.filter { points[it] == points.max() }

@Composable
private fun Insight(title: String, text: String, onClick: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().then(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)).padding(vertical = 2.dp)) {
        Text(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun RaceChart(race: Race, colors: Map<Int, Color>, me: Int, cursor: Float, zoom: ChartZoom, height: Dp, onScrub: (Float) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val grid = scheme.onSurfaceVariant.copy(alpha = 0.2f)
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = scheme.onSurfaceVariant)
    // Zoomed in, the height fits what is visible, but not the many gray curves in the background.
    val visible = race.steps.filterIndexed { index, step ->
        step.x < zoom.end * race.axisEnd && (race.steps.getOrNull(index + 1)?.x ?: race.axisEnd) > zoom.start * race.axisEnd
    }
    val seen = if (zoom.isZoomed && colors.isNotEmpty()) colors.keys else race.players.indices
    val highest = visible.maxOf { step -> seen.maxOf { step.points[it] } }.coerceAtLeast(1)
    // A season's curves only differ a little, so its axis does not have to start at zero.
    val lowest = visible.minOf { step -> seen.minOf { step.points[it] } }.let { if (zoom.isZoomed || it > highest / 3) it else 0 }
    val maximum by animateFloatAsState(maxOf(highest, lowest + 1).toFloat())
    val minimum by animateFloatAsState(lowest.toFloat())

    var width by remember { mutableIntStateOf(1) }
    Canvas(
        Modifier.fillMaxWidth().height(height).onSizeChanged { width = it.width }
            .chartPointer(onPoint = { onScrub(zoom.toChart(it / width) * race.axisEnd) }).chartZoom(zoom),
    ) {
        val top = 10.dp.toPx()
        val bottom = size.height - 20.dp.toPx()
        fun x(value: Float) = size.width * zoom.toView(value / race.axisEnd)
        fun y(points: Int) = bottom - (bottom - top) * (points - minimum) / (maximum - minimum)

        listOf(lowest, (lowest + highest) / 2, highest).distinct().forEach { value ->
            drawLine(grid, Offset(0f, y(value)), Offset(size.width, y(value)), 1.dp.toPx())
            // The lowest line has the time labels right below it.
            if (value != lowest) drawText(measurer.measure("$value", labelStyle), topLeft = Offset(2.dp.toPx(), y(value)))
        }
        var labelsEnd = 0f
        race.ticksAt(zoom.scale).forEach { tick ->
            val left = x(tick.x)
            if (left < 0 || left > size.width) return@forEach
            drawLine(grid, Offset(left, top), Offset(left, bottom), 1.dp.toPx())
            val label = measurer.measure(tick.label, labelStyle)
            val start = minOf(left, size.width - label.size.width)
            if (start >= labelsEnd) {
                drawText(label, topLeft = Offset(start, bottom + 4.dp.toPx()))
                labelsEnd = start + label.size.width + 8.dp.toPx()
            }
        }

        fun curve(player: Int) = Path().apply {
            race.steps.forEachIndexed { index, step ->
                if (index == 0) {
                    moveTo(x(0f), y(step.points[player]))
                } else {
                    lineTo(x(step.x), y(race.steps[index - 1].points[player]))
                    lineTo(x(step.x), y(step.points[player]))
                }
            }
            lineTo(x(race.axisEnd), y(race.finalPoints[player]))
        }

        // The own curve is drawn last, on top of all others.
        val order = race.players.indices.sortedBy {
            if (it == me) {
                2
            } else if (it in colors) {
                1
            } else {
                0
            }
        }
        fun DrawScope.draw(alpha: Float) = order.forEach { player ->
            val width = if (player == me) {
                4.dp
            } else if (player in colors) {
                2.5.dp
            } else {
                1.dp
            }
            val color = (colors[player] ?: scheme.onSurfaceVariant.copy(alpha = 0.3f)).let { it.copy(alpha = it.alpha * alpha) }
            drawPath(curve(player), color, style = Stroke(width.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        val edge = 8.dp.toPx() // so that the thick lines at the very top and bottom stay complete
        clipRect(top = top - edge, bottom = bottom + edge) {
            draw(alpha = 0.18f)
            clipRect(right = (x(cursor) + 1.dp.toPx()).coerceAtLeast(0f)) { draw(alpha = 1f) }
        }
        if (x(cursor) !in 0f..size.width) return@Canvas

        drawLine(
            scheme.onSurface.copy(alpha = 0.6f),
            Offset(x(cursor), top),
            Offset(x(cursor), bottom),
            1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
        )
        val now = race.stepAt(cursor)
        order.filter { it in colors }.forEach { player ->
            val center = Offset(x(cursor), y(now.points[player]))
            drawCircle(scheme.surfaceVariant, 7.dp.toPx(), center)
            drawCircle(colors.getValue(player), 5.dp.toPx(), center)
        }
    }
}
