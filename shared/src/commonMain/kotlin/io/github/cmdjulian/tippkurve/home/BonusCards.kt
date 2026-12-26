package io.github.cmdjulian.tippkurve.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.bonus.AnswerCount
import io.github.cmdjulian.tippkurve.bonus.BonusTrend
import io.github.cmdjulian.tippkurve.bonus.countAnswers
import io.github.cmdjulian.tippkurve.extraColors
import io.github.cmdjulian.tippkurve.kicktipp.BonusAnswer
import io.github.cmdjulian.tippkurve.kicktipp.BonusQuestion
import io.github.cmdjulian.tippkurve.kicktipp.BonusTip
import io.github.cmdjulian.tippkurve.kicktipp.OwnBonusTip
import io.github.cmdjulian.tippkurve.ui.HINT_MARK
import io.github.cmdjulian.tippkurve.ui.Hint
import io.github.cmdjulian.tippkurve.ui.PlayerBadge

private const val MAX_BALANCE_ROWS = 6
private const val MAX_ANSWERS = 8

/** Everybody's bonus points as bars with one piece per question, and faded what open questions would add today. */
@Composable
internal fun BonusBalancePanel(
    questions: List<BonusQuestion>,
    trends: Map<String, BonusTrend>,
    me: String?,
    playerColors: Map<String, Color>,
) {
    val colors = MaterialTheme.colorScheme
    val hasTrend = trends.values.any { it.pointsPerHit != null }
    val balances = questions.flatMap(BonusQuestion::answers).distinctBy(BonusAnswer::participantId).map { participant ->
        val id = participant.participantId
        Balance(
            participant,
            scored = questions.mapNotNull { question -> question.answers.find { it.participantId == id }?.points }.filter { it > 0 },
            expected = questions.mapNotNull { trends[it.id]?.points(id) }.filter { it > 0 },
        )
    }.sortedByDescending { if (hasTrend) it.total else it.scored.sum() }
    val maximum = balances.maxOfOrNull { it.scored.sum() + it.expected.sum() } ?: return
    if (maximum == 0) return

    Panel {
        if (hasTrend) {
            Hint("Die Tabelle der Liga von heute gilt als Endstand. Fragen, die sie nicht beantwortet, zählen hier nicht mit.") {
                Text("Wenn heute Schluss wäre$HINT_MARK", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        } else {
            Text("Bonuspunkte", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        Text(
            if (hasTrend) "Sichere Bonuspunkte, blass die vorläufigen, rechts der Gesamtstand" else "Jedes Stück ist eine Frage",
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
        )
        balances.filterIndexed { index, it -> index < MAX_BALANCE_ROWS || it.participant.participantId == me }.forEach { balance ->
            val participant = balance.participant
            val isMe = participant.participantId == me
            val color = playerColors[participant.participantId] ?: colors.onSurfaceVariant
            Row(
                Modifier.fillMaxWidth().heightIn(min = 28.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PlayerBadge(participant.name, color)
                Text(
                    participant.name,
                    Modifier.width(76.dp),
                    color = if (isMe) colors.primary else colors.onSurface,
                    fontWeight = if (isMe) FontWeight.Black else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                PointsBar(balance.scored, balance.expected, maximum, color, Modifier.weight(1f))
                val points = balance.scored.sum() + balance.expected.sum()
                Text(
                    pointsText(points),
                    Modifier.width(36.dp),
                    color = if (points > 0) colors.secondary else colors.onSurfaceVariant,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.End,
                )
                if (hasTrend) Text("${balance.total}", Modifier.width(40.dp), fontWeight = FontWeight.Black, textAlign = TextAlign.End)
            }
        }
    }
}

private class Balance(val participant: BonusAnswer, val scored: List<Int>, val expected: List<Int>) {
    val total: Int get() = participant.totalPoints + expected.sum()
}

@Composable
private fun PointsBar(scored: List<Int>, expected: List<Int>, maximum: Int, color: Color, modifier: Modifier) {
    val track = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f)
    Canvas(modifier.height(14.dp)) {
        val corner = CornerRadius(4.dp.toPx())
        val gap = 3.dp.toPx()
        drawRoundRect(track, cornerRadius = corner)
        var left = 0f
        (scored.map { it to true } + expected.map { it to false }).forEach { (points, isScored) ->
            val width = size.width * points / maximum
            drawRoundRect(
                if (isScored) color else color.copy(alpha = 0.35f),
                Offset(left, 0f),
                Size((width - gap).coerceAtLeast(1f), size.height),
                corner,
            )
            left += width
        }
    }
}

@Composable
internal fun BonusPanel(
    tip: BonusTip,
    me: String?,
    trend: BonusTrend?,
    teamCodes: Map<String, String>,
    playerColors: Map<String, Color>,
    onClick: () -> Unit,
    /** Replaces the text about the answers while they can still be changed. */
    input: @Composable (OwnBonusTip) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val question = tip.question
    val results = question?.results.orEmpty()
    val mine = question?.answers?.find { it.participantId == me }
    val isEditable = tip.own?.editable == true
    Panel(Modifier.clickable(enabled = question != null, onClick = onClick)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                if (isEditable) {
                    Text("Bis ${tip.own.deadline}", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                }
                Text(tip.own?.question ?: question?.question.orEmpty(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            val isDecided = results.isNotEmpty() && mine != null
            val points = if (isDecided) mine.points else mine?.let { trend?.points(it.participantId) }
            when {
                points != null -> Column(horizontalAlignment = Alignment.End) {
                    Text(
                        pointsText(points),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                        color = if (points > 0) colors.secondary else colors.onSurfaceVariant,
                    )
                    if (!isDecided) Text("vorläufig", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }

                results.isEmpty() -> Text(
                    question?.pointsRule.orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        if (isEditable) input(tip.own)

        Text(
            when {
                results.isNotEmpty() -> results.joinToString()
                trend != null -> "Stand heute: ${trend.teams.joinToString()}"
                else -> "Ergebnis steht noch aus"
            },
            color = if (results.isNotEmpty()) MaterialTheme.extraColors.gain else colors.onSurfaceVariant,
            fontWeight = if (results.isNotEmpty()) FontWeight.Bold else FontWeight.Normal,
        )
        // Equally high cards in a row have their answers on one line.
        Spacer(Modifier.weight(1f))
        val answers = question?.let { countAnswers(it, me, trend, teamCodes) }.orEmpty()
        if (answers.isNotEmpty()) {
            Answers(answers, me, playerColors, showPlayers = question?.answers.orEmpty().all { it.participantId in playerColors })
        }
        if (isEditable) return@Panel
        val own = tip.own?.answers ?: mine?.answers.orEmpty()
        when {
            own.isEmpty() && (tip.own != null || mine != null) -> Text("Nicht getippt", color = colors.onSurfaceVariant)
            answers.isEmpty() && own.isNotEmpty() -> Text("Dein Tipp: ${own.joinToString()}")
        }
    }
}

/** What everybody answered, the user's own first. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Answers(answers: List<AnswerCount>, me: String?, playerColors: Map<String, Color>, showPlayers: Boolean) {
    val colors = MaterialTheme.colorScheme
    val gain = MaterialTheme.extraColors.gain
    val shape = RoundedCornerShape(10.dp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        answers.take(MAX_ANSWERS).forEach { answer ->
            val isMine = answer.players.any { it.participantId == me }
            Row(
                Modifier
                    .clip(shape)
                    .background(
                        when {
                            answer.isCorrect -> gain.copy(alpha = 0.18f)
                            answer.isExpected -> colors.secondary.copy(alpha = 0.16f)
                            else -> colors.surface
                        },
                    )
                    .border(1.dp, if (isMine) colors.primary else MaterialTheme.extraColors.cardBorder, shape)
                    .semantics(mergeDescendants = true) { if (answer.isCorrect) contentDescription = "Richtig" }
                    .heightIn(min = 32.dp)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (answer.isCorrect) Text("✓", color = gain, fontWeight = FontWeight.Black)
                Text(
                    answer.answer,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (answer.isCorrect) gain else colors.onSurface,
                )
                if (showPlayers) {
                    answer.players.forEach { PlayerBadge(it.name, playerColors.getValue(it.participantId)) }
                } else {
                    Text("${answer.players.size}×", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                }
            }
        }
        val more = answers.size - MAX_ANSWERS
        if (more > 0) {
            Text(
                "+$more weitere",
                Modifier.padding(vertical = 8.dp),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
        }
    }
}
