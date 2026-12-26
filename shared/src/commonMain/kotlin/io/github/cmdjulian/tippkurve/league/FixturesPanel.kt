package io.github.cmdjulian.tippkurve.league

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cmdjulian.tippkurve.extraColors
import io.github.cmdjulian.tippkurve.home.CardGrid
import io.github.cmdjulian.tippkurve.home.Message
import io.github.cmdjulian.tippkurve.home.Panel
import io.github.cmdjulian.tippkurve.home.germanTime
import io.github.cmdjulian.tippkurve.kicktipp.stageOf
import io.github.cmdjulian.tippkurve.race.LiveBadge
import kotlinx.coroutines.delay
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

/** The matches of one matchday, with a card for every day. */
@Composable
internal fun FixturesPanel(day: FixtureDay) {
    if (day.fixtures.isEmpty()) return Message("Für diesen Spieltag gibt es noch keine Spiele.")
    // The page can stay open past midnight, when "today" becomes "yesterday".
    val now by produceState(germanTime(Clock.System.now())) {
        while (true) {
            delay(1.minutes)
            value = germanTime(Clock.System.now())
        }
    }
    val dates = remember(day, now) { fixtureDates(day.fixtures, now) }
    // Usually all matches have the same rule, which the rules explain.
    val hasSeveralRules = day.fixtures.distinctBy(Fixture::rule).size > 1
    // Every matchday starts at the top.
    key(day.matchday) {
        CardGrid(maxColumns = 1) {
            items(dates) { date ->
                Panel {
                    Text(date.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
                    date.times.forEachIndexed { index, time ->
                        if (index > 0) HorizontalDivider(color = MaterialTheme.extraColors.cardBorder)
                        if (time.time.isNotEmpty()) {
                            Text(time.time, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        time.fixtures.forEach { FixtureLine(it, day.overview.stageOf(it.match.home, it.match.away), hasSeveralRules) }
                    }
                }
            }
        }
    }
}

@Composable
private fun FixtureLine(fixture: Fixture, finalStage: String?, showRule: Boolean) {
    val match = fixture.match
    val colors = MaterialTheme.colorScheme
    val nameStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 14.5.sp, lineHeight = 20.sp, letterSpacing = 0.sp)
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(match.home, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End, style = nameStyle)
            Text(
                match.score?.toString() ?: "–:–",
                Modifier.widthIn(min = 68.dp).semantics { if (match.score == null) contentDescription = "noch kein Ergebnis" },
                color = if (match.score == null) colors.onSurfaceVariant else colors.onSurface,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center,
            )
            Text(match.away, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, style = nameStyle)
        }
        val notes = listOfNotNull(
            finalStage,
            fixture.stage,
            fixture.resultNote,
            fixture.deadlineNote,
            // Only breaks between the notes.
            fixture.rule.takeIf { showRule }?.replace(' ', '\u00A0'),
        ).filter(String::isNotEmpty)
        if (fixture.isLive || notes.isNotEmpty()) {
            Row(
                Modifier.padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (fixture.isLive) LiveBadge()
                if (notes.isNotEmpty()) {
                    Text(
                        notes.joinToString(" · "),
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
