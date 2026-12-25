package io.github.cmdjulian.tippkurve.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cmdjulian.tippkurve.bonus.BonusTrend
import io.github.cmdjulian.tippkurve.extraColors
import io.github.cmdjulian.tippkurve.kicktipp.BonusAnswer
import io.github.cmdjulian.tippkurve.kicktipp.BonusQuestion
import io.github.cmdjulian.tippkurve.kicktipp.BonusTip
import io.github.cmdjulian.tippkurve.kicktipp.MatchResult
import io.github.cmdjulian.tippkurve.kicktipp.MatchdayOverview
import io.github.cmdjulian.tippkurve.kicktipp.OwnTip
import io.github.cmdjulian.tippkurve.kicktipp.RankingRow
import io.github.cmdjulian.tippkurve.race.LiveBadge
import io.github.cmdjulian.tippkurve.race.RaceLoader
import io.github.cmdjulian.tippkurve.race.RaceScreen
import io.github.cmdjulian.tippkurve.ui.HINT_MARK
import io.github.cmdjulian.tippkurve.ui.Hint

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
internal fun TipsTab(state: HomeState, overview: MatchdayOverview, raceLoader: RaceLoader) {
    val tips = state.tips
    var selected by remember(overview) { mutableStateOf<Int?>(null) }
    var showRace by remember(overview.matchday, state.season) { mutableStateOf(false) }
    if (showRace) RaceScreen(state, overview, raceLoader) { showRace = false }
    if (tips.isEmpty()) return Message("Für diesen Spieltag gibt es noch keine Spiele.")
    CardGrid {
        state.me?.let { me ->
            fullLine {
                Text(
                    "${me.matchdayPoints} Punkte an diesem Spieltag",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
        if (overview.matches.any { it.score != null }) {
            fullLine { RaceButton(live = overview.matches.any { it.score != null && !it.finished }) { showRace = true } }
        }
        items(tips) { tip ->
            val index = overview.matches.indexOfFirst { it.home == tip.home && it.away == tip.away }
            TipPanel(
                tip = tip,
                result = overview.matches.getOrNull(index),
                points = state.me?.tips?.getOrNull(index)?.points,
                known = state.season == null || state.me != null,
                onClick = { selected = index.takeIf { it >= 0 } },
            )
        }
    }
    selected?.let { index ->
        val match = overview.matches[index]
        DetailSheet(
            title = "${match.home} – ${match.away}",
            subtitle = match.score?.let { "Ergebnis: $it" } ?: "Anstoß: ${match.kickoff}",
            rows = overview.ranking.map { row ->
                val tip = row.tips.getOrNull(index)
                val mine = state.isMe(row.participantId, row.name)
                DetailRow(
                    name = row.name,
                    isMe = mine,
                    // Before kick-off Kicktipp hides all tips here, but the user's own is known from the form.
                    answer = (tip?.tip ?: tips.find { mine && it.home == match.home && it.away == match.away }?.tip)
                        ?.toString().orEmpty(),
                    points = pointsText(tip?.points.takeIf { match.score != null }),
                    totalPoints = row.totalPoints,
                )
            },
            onDismiss = { selected = null },
        )
    }
}

@Composable
private fun RaceButton(live: Boolean, onClick: () -> Unit) {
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
        Text("›", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
private fun TipPanel(
    tip: OwnTip,
    result: MatchResult?,
    points: Int? = null,
    /** False if the app does not know which participant the user is. */
    known: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Panel(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)) {
        CardHeader {
            Text(tip.kickoff, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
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
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = listPadding,
    onSelectMe: (RankingRow?) -> Unit,
) {
    val known = overview.ranking.any { it.participantId == participantId }
    LazyColumn(
        modifier.fillMaxSize(),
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
        item { RankingHeader() }
        items(overview.ranking, key = RankingRow::participantId) { row ->
            RankingLine(
                row = row,
                isMe = row.participantId == participantId,
                modifier = if (known) Modifier else Modifier.clickable { onSelectMe(row) },
            )
        }
        if (known) {
            item { TextButton(onClick = { onSelectMe(null) }) { Text("Anderen Namen wählen") } }
        }
    }
}

private val positionWidth = 34.dp
private val changeWidth = 40.dp
private val pointsWidth = 54.dp

@Composable
private fun RankingHeader() {
    val style = MaterialTheme.typography.labelMedium
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Text("Pos", Modifier.width(positionWidth), color, style = style)
        Hint("Plätze, die jemand an diesem Spieltag gewonnen (▲) oder verloren (▼) hat.", Modifier.width(changeWidth)) {
            Text("+/-", color = color, style = style)
        }
        Text("Name", Modifier.weight(1f), color, style = style)
        Hint("Punkte an dem Spieltag, der oben ausgewählt ist.", Modifier.width(pointsWidth)) {
            Text("Spieltag", Modifier.fillMaxWidth(), color, style = style, textAlign = TextAlign.End)
        }
        Hint("Alle Punkte der Saison, mit Bonus.", Modifier.width(pointsWidth + 6.dp)) {
            Text("Gesamt", Modifier.fillMaxWidth(), color, style = style, textAlign = TextAlign.End)
        }
    }
}

@Composable
private fun RankingLine(row: RankingRow, isMe: Boolean, modifier: Modifier = Modifier) {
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
        Text("${row.position}.", Modifier.width(positionWidth), color = strong, fontWeight = FontWeight.Bold)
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
        Text("${row.matchdayPoints}", Modifier.width(pointsWidth), color = muted, textAlign = TextAlign.End)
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
internal fun OpenTipsTab(state: HomeState) {
    val upcoming = state.upcoming
    if (state.upcomingFailed) return Message("Die offenen Tipps konnten nicht geladen werden. Zieh zum Aktualisieren.")
    if (upcoming == null) return Message("Offene Tipps werden geladen …")
    val open = upcoming.filter { matchday -> matchday.tips.any(OwnTip::isOpen) }
    if (open.isEmpty()) return Message("Alles getippt! In den nächsten Spieltagen ist nichts mehr offen.")
    CardGrid {
        open.forEach { matchday ->
            fullLine {
                Text(
                    "${matchday.matchday}. Spieltag",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            items(matchday.tips.filter(OwnTip::isOpen)) { TipPanel(it, result = null) }
        }
    }
}

@Composable
internal fun BonusTab(state: HomeState) {
    val bonus = state.bonus
    if (state.bonusFailed) return Message("Die Bonustipps konnten nicht geladen werden. Zieh zum Aktualisieren.")
    if (bonus == null) return Message("Bonustipps werden geladen …")
    if (bonus.isEmpty()) return Message("In dieser Tipprunde gibt es keine Bonusfragen.")
    var selected by remember(bonus) { mutableStateOf<BonusQuestion?>(null) }
    val trends = remember(bonus, state.leagueTable, state.overview) { state.bonusTrends }
    CardGrid {
        if (trends.values.any { it.pointsPerHit != null }) {
            item { ProjectionPanel(state, bonus.mapNotNull { it.question }, trends) }
        }
        items(bonus) { tip ->
            val mine = tip.question?.answers?.find { state.isMe(it.participantId, it.name) }
            BonusPanel(tip, mine, trends[tip.question?.id], onClick = { selected = tip.question })
        }
    }
    selected?.let { question ->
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
        )
    }
}

/** Falls back to the number of correct answers if the points for them are unknown. */
private fun trendText(trend: BonusTrend, participantId: String): String {
    val hits = trend.hits[participantId] ?: return "–"
    return if (trend.pointsPerHit != null) pointsText(trend.points(participantId)) else "$hits richtig"
}

private const val MAX_PROJECTED_ROWS = 5

/** The ranking as it would be if all questions with a trend were decided today. */
@Composable
private fun ProjectionPanel(state: HomeState, questions: List<BonusQuestion>, trends: Map<String, BonusTrend>) {
    val colors = MaterialTheme.colorScheme
    val participants = questions.flatMap(BonusQuestion::answers).distinctBy(BonusAnswer::participantId)
        .map { it to trends.values.sumOf { trend -> trend.points(it.participantId) ?: 0 } }
        .sortedByDescending { (participant, points) -> participant.totalPoints + points }
    val visible = participants.withIndex().filter { (index, entry) ->
        index < MAX_PROJECTED_ROWS || state.isMe(entry.first.participantId, entry.first.name)
    }
    Panel {
        Hint("Die Tabelle der Liga von heute gilt als Endstand. Fragen, die sie nicht beantwortet, zählen hier nicht mit.") {
            Text("Wenn heute Schluss wäre$HINT_MARK", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        Text(
            "Vorläufige Bonuspunkte aus ${trends.size} offenen Fragen nach aktueller Tabelle",
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
        )
        visible.forEach { (_, entry) ->
            val (participant, points) = entry
            val total = participant.totalPoints + points
            val position = 1 + participants.count { (other, extra) -> other.totalPoints + extra > total }
            val isMe = state.isMe(participant.participantId, participant.name)
            Row(Modifier.fillMaxWidth()) {
                Text(
                    "$position. ${participant.name}",
                    Modifier.weight(1f),
                    color = if (isMe) colors.primary else colors.onSurface,
                    fontWeight = if (isMe) FontWeight.Black else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(pointsText(points), color = if (points > 0) colors.secondary else colors.onSurfaceVariant)
                Text(
                    "$total",
                    Modifier.width(pointsWidth),
                    fontWeight = FontWeight.Black,
                    textAlign = TextAlign.End,
                )
            }
        }
    }
}

@Composable
private fun BonusPanel(tip: BonusTip, mine: BonusAnswer?, trend: BonusTrend?, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val results = tip.question?.results.orEmpty()
    // The tip form spells names out, the group overview only has short forms.
    val answers = tip.own?.answers ?: mine?.answers.orEmpty()
    Panel(Modifier.clickable(enabled = tip.question != null, onClick = onClick)) {
        CardHeader {
            Text(
                tip.own?.deadline ?: tip.question?.deadline.orEmpty(),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
            if (results.isNotEmpty() && mine != null) {
                Points(mine.points)
            } else if (trend != null && mine != null) {
                Text(
                    "vorläufig ${trendText(trend, mine.participantId)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = if ((trend.hits[mine.participantId] ?: 0) > 0) colors.secondary else colors.onSurfaceVariant,
                )
            } else {
                Text(
                    tip.question?.pointsRule.orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        Text(
            tip.own?.question ?: tip.question?.question.orEmpty(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        if (answers.isNotEmpty()) {
            Text("Dein Tipp: ${answers.joinToString()}")
        } else if (!tip.isOpen && (tip.own != null || mine != null)) {
            Text("Nicht getippt", color = colors.onSurfaceVariant)
        }
        if (tip.isOpen && tip.own != null) {
            val missing = tip.own.slots - tip.own.answers.size
            Text(
                if (tip.own.slots == 1) "Noch nicht getippt" else "Noch $missing von ${tip.own.slots} Antworten offen",
                color = colors.primary,
            )
        }
        Text(
            when {
                results.isNotEmpty() -> "Ergebnis: ${results.joinToString()}"
                trend != null -> "Stand heute: ${trend.teams.joinToString()}"
                else -> "Ergebnis steht noch aus"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
    }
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
