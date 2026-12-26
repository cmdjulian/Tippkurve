package io.github.cmdjulian.tippkurve.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cmdjulian.tippkurve.bonus.BonusTrend
import io.github.cmdjulian.tippkurve.duel.DuelPanel
import io.github.cmdjulian.tippkurve.duel.FormPanel
import io.github.cmdjulian.tippkurve.extraColors
import io.github.cmdjulian.tippkurve.highlightOnRed
import io.github.cmdjulian.tippkurve.kicktipp.BonusAnswer
import io.github.cmdjulian.tippkurve.kicktipp.BonusQuestion
import io.github.cmdjulian.tippkurve.kicktipp.BonusTip
import io.github.cmdjulian.tippkurve.kicktipp.MatchResult
import io.github.cmdjulian.tippkurve.kicktipp.MatchdayNames
import io.github.cmdjulian.tippkurve.kicktipp.MatchdayOverview
import io.github.cmdjulian.tippkurve.kicktipp.OwnBonusTip
import io.github.cmdjulian.tippkurve.kicktipp.OwnTip
import io.github.cmdjulian.tippkurve.kicktipp.RankingRow
import io.github.cmdjulian.tippkurve.kicktipp.stageOf
import io.github.cmdjulian.tippkurve.race.LiveBadge
import io.github.cmdjulian.tippkurve.race.RaceScreen
import io.github.cmdjulian.tippkurve.ui.Chevron
import io.github.cmdjulian.tippkurve.ui.ChevronDirection
import io.github.cmdjulian.tippkurve.ui.Hint
import io.github.cmdjulian.tippkurve.ui.PositionMark
import io.github.cmdjulian.tippkurve.ui.TippedMark
import io.github.cmdjulian.tippkurve.ui.playerColors
import io.github.cmdjulian.tippkurve.ui.rememberKeyboardListState

private val listPadding = PaddingValues(cardSpacing)

@Composable
internal fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, MaterialTheme.extraColors.cardBorder, RoundedCornerShape(18.dp))
            .then(modifier)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
internal fun TipsTab(state: HomeState, overview: MatchdayOverview, dueTips: MissingTips?, viewModel: HomeViewModel) {
    val tips = state.tips
    var selected by remember(overview) { mutableStateOf<Int?>(null) }
    val hasStarted = overview.matches.any { it.score != null }
    var showRace by remember(overview.matchday, state.season) { mutableStateOf(false) }
    if (showRace) RaceScreen(state, overview, viewModel.raceLoader) { showRace = false }
    if (tips.isEmpty()) return Message("Für diesen Spieltag gibt es noch keine Spiele.")
    CardGrid {
        dueTips?.let { due ->
            fullLine {
                DueTipsPanel(due, state.matchdayNames, onClick = { viewModel.selectMatchday(due.matchday) }.takeIf { due.matchday != overview.matchday })
            }
        }
        if (hasStarted) {
            fullLine {
                RaceButton(live = overview.matches.any { it.score != null && !it.finished }, points = state.me?.matchdayPoints) { showRace = true }
            }
        }
        items(tips) { tip ->
            val index = overview.matches.indexOfFirst { it.home == tip.home && it.away == tip.away }
            TipPanel(
                tip = tip,
                stage = overview.stageOf(tip.home, tip.away),
                result = overview.matches.getOrNull(index),
                points = state.me?.tips?.getOrNull(index)?.points,
                known = state.season == null || state.me != null,
                onClick = { selected = index.takeIf { it >= 0 } },
                input = if (tip.id == null) null else ({ EditableTip(tip, state, viewModel) }),
            )
        }
    }
    // Whoever types keeps typing after the arrow keys led to the next match.
    var keepsTyping by remember(overview) { mutableStateOf(false) }
    selected?.let { index ->
        val match = overview.matches[index]
        val own = tips.find { it.home == match.home && it.away == match.away }
        fun stepTo(target: Int, typing: Boolean) {
            if (target !in overview.matches.indices) return
            keepsTyping = typing
            selected = target
        }
        DetailSheet(
            title = "${match.home} – ${match.away}",
            subtitle = listOfNotNull(
                overview.stageOf(match.home, match.away),
                match.score?.let { "Ergebnis: $it" } ?: "Anstoß: ${match.kickoff}",
            ).joinToString(" · "),
            onPrevious = { stepTo(index - 1, typing = false) }.takeIf { index > 0 },
            onNext = { stepTo(index + 1, typing = false) }.takeIf { index < overview.matches.lastIndex },
            input = if (own?.id == null) {
                null
            } else {
                (
                    {
                        // The fields must never carry over what was typed for another match.
                        key(own.id) { EditableTip(own, state, viewModel, autoFocus = keepsTyping) { stepTo(index + it, typing = true) } }
                    }
                    )
            },
            rows = overview.ranking.map { row ->
                val tip = row.tips.getOrNull(index)
                val mine = state.isMe(row.participantId, row.name)
                DetailRow(
                    name = row.name,
                    isMe = mine,
                    // Before kick-off Kicktipp hides all tips here, but the user's own is known from the form.
                    answer = (tip?.tip ?: own?.tip.takeIf { mine })?.toString().orEmpty(),
                    points = pointsText(tip?.points.takeIf { match.score != null }),
                    totalPoints = row.totalPoints,
                    hiddenAnswer = (tip?.placed == true).takeIf { match.score == null },
                )
            },
            onDismiss = {
                selected = null
                keepsTyping = false
            },
        ) {
            FormPanel(match, viewModel.formLoader)
            DuelPanel(state, match, viewModel.duelLoader, viewModel.duelTips)
        }
    }
}

@Composable
private fun EditableTip(tip: OwnTip, state: HomeState, viewModel: HomeViewModel, autoFocus: Boolean = false, onLeave: ((Int) -> Unit)? = null) {
    TipInput(
        tip = tip,
        draft = state.drafts[tip.id],
        status = state.saveStatus[tip.id],
        onChange = { viewModel.editTip(tip, it) },
        onSave = viewModel::saveNow,
        autoFocus = autoFocus,
        onLeave = onLeave,
    )
}

/** [onClick] leads to the matchday, and is null if it is already open. */
@Composable
private fun DueTipsPanel(due: MissingTips, names: MatchdayNames, onClick: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    Panel(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CountBadge(due.tips.size)
            Column(Modifier.weight(1f)) {
                Text(
                    "${if (due.tips.size == 1) "Tipp fehlt" else "Tipps fehlen"} für ${names.accusative(due.matchday)}",
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "Erster Anstoß: ${due.kickoff} Uhr",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
            if (onClick != null) Chevron(ChevronDirection.Right, colors.primary)
        }
    }
}

/** The bubble for things that wait for the user. */
@Composable
internal fun CountBadge(count: Int, modifier: Modifier = Modifier, onRed: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Badge(
        modifier,
        containerColor = if (onRed) colors.onPrimaryContainer else colors.primaryContainer,
        contentColor = if (onRed) colors.primaryContainer else colors.onPrimaryContainer,
    ) { Text("$count", fontWeight = FontWeight.Bold) }
}

@Composable
private fun RaceButton(live: Boolean, points: Int?, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "Punktekurve",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                "Wer lag wann vorn?",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        if (live) LiveBadge()
        if (points != null) {
            Hint("Deine Punkte an diesem Spieltag", isButton = true) {
                Text(
                    "+$points",
                    Modifier.semantics { contentDescription = "$points Punkte an diesem Spieltag" },
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Black,
                    color = highlightOnRed,
                )
            }
        }
        Chevron(ChevronDirection.Right, MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
private fun TipPanel(
    tip: OwnTip,
    /** Set if the name of the round is not enough. */
    stage: String?,
    result: MatchResult?,
    points: Int? = null,
    /** False if the app does not know which participant the user is. */
    known: Boolean = true,
    onClick: (() -> Unit)? = null,
    /** Replaces the text about the tip while it can still be changed. */
    input: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Panel(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)) {
        CardHeader {
            Text(listOfNotNull(tip.kickoff, stage).joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            if (result?.score != null && points != null) {
                Points(points)
            }
        }
        // Room for two lines, so that all matches have the same height.
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            // Without extra letter spacing, "Mönchengladbach" fits into one line.
            val nameStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 14.5.sp, lineHeight = 20.sp, letterSpacing = 0.sp)
            Text(tip.home, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, style = nameStyle)
            Text(
                result?.score?.toString() ?: "–:–",
                Modifier.padding(horizontal = 8.dp),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
            )
            Text(tip.away, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End, style = nameStyle)
        }
        if (input != null) return@Panel input()
        Text(
            when {
                !known -> "Wähle unter „Tabelle“ deinen Namen"
                tip.tip != null -> "Dein Tipp: ${tip.tip}"
                tip.editable -> "Noch nicht getippt"
                else -> "Nicht getippt"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (tip.isOpen) colors.primary else colors.onSurfaceVariant,
        )
    }
}

@Composable
internal fun RankingTab(
    overview: MatchdayOverview,
    participantId: String?,
    /** Shown instead of the points of the matchday, as long as there are none. */
    placedTips: Map<String, Int>?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = listPadding,
    state: LazyListState = rememberKeyboardListState(),
    onSelectMe: (RankingRow) -> Unit,
) {
    val known = overview.ranking.any { it.participantId == participantId }
    LazyColumn(
        modifier.fillMaxSize(),
        state = state,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (!known) {
            item {
                Text(
                    "Dein Name ließ sich nicht automatisch erkennen. Tippe hier einmal darauf.",
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
        item { RankingHeader(showPlaced = placedTips != null) }
        items(overview.ranking, key = RankingRow::participantId) { row ->
            RankingLine(
                row = row,
                isMe = row.participantId == participantId,
                placed = placedTips?.let { it[row.participantId] ?: 0 },
                matches = overview.matches.size,
                modifier = if (known) Modifier else Modifier.clickable { onSelectMe(row) },
            )
        }
    }
}

private val positionWidth = 34.dp
private val changeWidth = 40.dp
private val pointsWidth = 54.dp

@Composable
private fun RankingHeader(showPlaced: Boolean) {
    val style = MaterialTheme.typography.labelMedium
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Text("Pos", Modifier.width(positionWidth), color, style = style)
        Hint("Plätze, die jemand an diesem Spieltag gewonnen (▲) oder verloren (▼) hat.", Modifier.width(changeWidth)) {
            Text("+/-", color = color, style = style)
        }
        Text("Name", Modifier.weight(1f), color, style = style)
        val explanation = if (showPlaced) {
            "Wer schon getippt hat. Bei unvollständigen Tipps steht hier die Anzahl der Spiele."
        } else {
            "Punkte an dem Spieltag, der oben ausgewählt ist."
        }
        Hint(explanation, Modifier.width(pointsWidth)) {
            Text(if (showPlaced) "Getippt" else "Spieltag", Modifier.fillMaxWidth(), color, style = style, textAlign = TextAlign.End)
        }
        Hint("Alle Punkte der Saison, mit Bonus.", Modifier.width(pointsWidth + 6.dp)) {
            Text("Gesamt", Modifier.fillMaxWidth(), color, style = style, textAlign = TextAlign.End)
        }
    }
}

@Composable
private fun RankingLine(row: RankingRow, isMe: Boolean, placed: Int?, matches: Int, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isMe) colors.primaryContainer else colors.surfaceVariant)
            .border(1.dp, if (isMe) Color.Transparent else MaterialTheme.extraColors.cardBorder, RoundedCornerShape(12.dp))
            .then(modifier)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val muted = if (isMe) colors.onPrimaryContainer else colors.onSurfaceVariant
        val strong = if (isMe) colors.onPrimaryContainer else colors.onSurface
        Box(Modifier.width(positionWidth)) { PositionMark(row.position, strong) }
        Text(
            when {
                row.positionChange > 0 -> "▲${row.positionChange}"
                row.positionChange < 0 -> "▼${-row.positionChange}"
                else -> "•"
            },
            Modifier.width(changeWidth),
            style = MaterialTheme.typography.labelMedium,
            color = if (row.positionChange > 0 && !isMe) MaterialTheme.extraColors.gain else muted,
        )
        Text(
            row.name,
            Modifier.weight(1f),
            color = strong,
            fontWeight = if (isMe) FontWeight.Black else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Box(Modifier.width(pointsWidth), contentAlignment = Alignment.CenterEnd) {
            when (placed) {
                null -> Text("${row.matchdayPoints}", color = muted)
                0, matches -> TippedMark(tipped = placed > 0, onRed = isMe)
                else -> Text("$placed/$matches", color = strong, fontWeight = FontWeight.Bold)
            }
        }
        Text(
            "${row.totalPoints}",
            Modifier.width(pointsWidth + 6.dp),
            color = strong,
            fontWeight = FontWeight.Black,
            textAlign = TextAlign.End,
        )
    }
}

@Composable
internal fun BonusTab(state: HomeState, viewModel: HomeViewModel) {
    val bonus = state.bonus
    if (state.bonusFailed) return Message("Die Bonustipps konnten nicht geladen werden. Zieh zum Aktualisieren.")
    if (bonus == null) return Message("Bonustipps werden geladen …")
    if (bonus.isEmpty()) return Message("In dieser Tipprunde gibt es keine Bonusfragen.")
    var selected by remember(state.community, state.season) { mutableStateOf<String?>(null) }
    val trends = remember(bonus, state.leagueTable, state.overview) { state.bonusTrends }
    val participants = bonus.mapNotNull(BonusTip::question).flatMap(BonusQuestion::answers).distinctBy(BonusAnswer::participantId)
    val me = participants.find { state.isMe(it.participantId, it.name) }?.participantId
    val colors = playerColors(participants.map(BonusAnswer::participantId), me)
    CardGrid(minColumnWidth = 400.dp, maxColumns = 3, fillLastRow = true) {
        if (bonus.any { it.question?.results?.isNotEmpty() == true } || trends.values.any { it.pointsPerHit != null }) {
            fullLine { BonusBalancePanel(bonus.mapNotNull(BonusTip::question), trends, me, colors) }
        }
        items(bonus) { tip ->
            BonusPanel(
                tip = tip,
                me = me,
                trend = trends[tip.question?.id],
                teamCodes = state.overview?.teamCodes.orEmpty(),
                playerColors = colors,
                onClick = { selected = tip.question?.id },
            ) { own ->
                EditableBonusTip(own, state, viewModel)
            }
        }
    }
    val questions = bonus.filter { it.question != null }
    val index = questions.indexOfFirst { it.question?.id == selected }
    questions.getOrNull(index)?.question?.let { question ->
        val own = questions[index].own?.takeIf { it.editable }
        val decided = question.results.isNotEmpty()
        val trend = trends[question.id]
        DetailSheet(
            title = question.question,
            subtitle = when {
                decided -> "Ergebnis: ${question.results.joinToString()}"
                trend != null -> "Noch offen. Stand heute: ${trend.teams.joinToString()}"
                else -> "Ergebnis steht noch aus"
            },
            pointsTitle = if (trend != null) "Vorläufig" else "Punkte",
            rows = question.answers.map {
                DetailRow(
                    name = it.name,
                    isMe = state.isMe(it.participantId, it.name),
                    answer = it.answers.joinToString(),
                    points = when {
                        decided -> pointsText(it.points)
                        trend != null -> trendText(trend, it.participantId)
                        else -> pointsText(null)
                    },
                    totalPoints = it.totalPoints,
                )
            },
            onDismiss = { selected = null },
            onPrevious = questions.getOrNull(index - 1)?.let { { selected = it.question?.id } },
            onNext = questions.getOrNull(index + 1)?.let { { selected = it.question?.id } },
        ) {
            if (own != null) {
                key(own.question) { Box(Modifier.padding(bottom = 20.dp)) { EditableBonusTip(own, state, viewModel) } }
            }
        }
    }
}

@Composable
private fun EditableBonusTip(tip: OwnBonusTip, state: HomeState, viewModel: HomeViewModel) {
    BonusInput(
        tip = tip,
        draft = state.bonusDrafts[tip.question].orEmpty(),
        status = state.saveStatus[tip.question],
        onChange = { field, value -> viewModel.editBonusTip(tip, field, value) },
        onSave = viewModel::saveNow,
    )
}

/** Falls back to the number of correct answers if the points for them are unknown. */
private fun trendText(trend: BonusTrend, participantId: String): String {
    val hits = trend.hits[participantId] ?: return "–"
    return if (trend.pointsPerHit != null) pointsText(trend.points(participantId)) else "$hits richtig"
}

/** The date and the points of a card, equally high whether there are points or not. */
@Composable
private fun CardHeader(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 20.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun Points(points: Int) {
    val colors = MaterialTheme.colorScheme
    Text(
        if (points > 0) "+$points" else "0",
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = if (points > 0) colors.secondary else colors.onSurfaceVariant,
    )
}
