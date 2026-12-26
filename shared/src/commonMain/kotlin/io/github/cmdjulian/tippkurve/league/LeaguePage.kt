package io.github.cmdjulian.tippkurve.league

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.cmdjulian.tippkurve.home.MatchdaySwitcher
import io.github.cmdjulian.tippkurve.home.Message
import io.github.cmdjulian.tippkurve.home.PageContext
import io.github.cmdjulian.tippkurve.home.cardSpacing
import io.github.cmdjulian.tippkurve.home.oneLineBreakpoint
import io.github.cmdjulian.tippkurve.ui.ActionIcon
import io.github.cmdjulian.tippkurve.ui.AppIcon
import io.github.cmdjulian.tippkurve.ui.PageKeys
import io.github.cmdjulian.tippkurve.ui.SegmentedChoice
import io.github.cmdjulian.tippkurve.ui.digitIndex
import io.github.cmdjulian.tippkurve.ui.isShortcut
import kotlin.math.absoluteValue

/** Longer lines would only move names away from their numbers. */
private val pageWidth = 760.dp
private val minSwipe = 56.dp

/** Fixtures, league table and rules of the open group. */
@Composable
internal fun LeaguePage(context: PageContext) {
    val slug = context.community.slug
    val seasonId = context.season?.id
    val viewModel = viewModel(key = "league/$slug/${seasonId.orEmpty()}") { LeagueViewModel(LeagueRepository(slug, seasonId)) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel, context.refreshes) { viewModel.show(context.refreshes) }
    LaunchedEffect(state.sessionExpired) {
        if (state.sessionExpired) {
            viewModel.leaveExpiredSession()
            context.onSessionExpired()
        }
    }

    var pickerOpen by remember { mutableStateOf(false) }
    PageKeys { event ->
        val section = event.digitIndex?.takeIf { !event.isShortcut }?.let(LeagueSection.entries::getOrNull)
        when {
            section != null -> viewModel.select(section)
            !event.isShortcut || state.section != LeagueSection.Fixtures -> return@PageKeys false
            event.key == Key.DirectionLeft -> viewModel.step(-1)
            event.key == Key.DirectionRight -> viewModel.step(1)
            event.key == Key.G && state.switcher != null -> pickerOpen = true
            else -> return@PageKeys false
        }
        true
    }

    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val wide = maxWidth >= oneLineBreakpoint
        val choices: @Composable () -> Unit = {
            when (state.section) {
                LeagueSection.Fixtures -> state.switcher?.let {
                    MatchdaySwitcher(it, state.nextMatchday.takeIf { seasonId == null }, pickerOpen, { open -> pickerOpen = open }, viewModel::selectMatchday)
                }

                LeagueSection.Table -> TableChips(state.options, viewModel::selectTable)

                LeagueSection.Rules -> Unit
            }
        }
        Column(Modifier.widthIn(max = pageWidth).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            val sections: @Composable (Modifier) -> Unit = { modifier ->
                SegmentedChoice(LeagueSection.entries, state.section, LeagueSection::title, modifier, viewModel::select)
            }
            val competitions: @Composable () -> Unit = {
                if (state.section == LeagueSection.Table && state.competitions.size > 1) TableChips(state.competitions, viewModel::selectTable)
            }
            if (wide) {
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = cardSpacing), verticalAlignment = Alignment.CenterVertically) {
                    sections(Modifier.width(330.dp))
                    Spacer(Modifier.weight(1f))
                    choices()
                }
                competitions()
            } else {
                sections(Modifier.fillMaxWidth().padding(start = cardSpacing, end = cardSpacing, top = 4.dp))
                competitions()
                Box(Modifier.padding(top = 4.dp)) { choices() }
            }
            SectionContent(state, viewModel)
        }
    }
    state.explanation?.let { RuleExplanationSheet(it, onRetry = { viewModel.explain(it.rule) }, onDismiss = viewModel::closeExplanation) }
}

@Composable
private fun ColumnScope.SectionContent(state: LeagueState, viewModel: LeagueViewModel) {
    val section = state.section
    val error = state.errors[section]
    val hasContent = state.hasContent(section)
    if (error != null && hasContent) OutdatedNotice(error, viewModel::retry)
    Box(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .onSwipe(enabled = section == LeagueSection.Fixtures) { viewModel.step(it) },
        contentAlignment = Alignment.TopCenter,
    ) {
        val day = state.day
        val table = state.table
        val rules = state.rules
        when {
            error != null && !hasContent -> Message(error, action = "Erneut versuchen", viewModel::retry)
            section == LeagueSection.Fixtures && day != null -> FixturesPanel(day)
            section == LeagueSection.Table && table != null -> TeamTablesPanel(table, state.competitions.singleOrNull()?.label.orEmpty())
            section == LeagueSection.Rules && rules != null -> RulesPanel(rules, viewModel::explain)
            else -> Message("${section.title} ${if (section == LeagueSection.Rules) "werden" else "wird"} geladen …")
        }
    }
}

/** What is on screen may be older than it seems. */
@Composable
private fun OutdatedNotice(error: String, onRetry: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "Nicht aktualisiert: $error",
            Modifier.weight(1f),
            color = MaterialTheme.colorScheme.secondary,
            style = MaterialTheme.typography.bodyMedium,
        )
        ActionIcon(AppIcon.Refresh, "Erneut versuchen", onClick = onRetry)
    }
}

@Composable
private fun TableChips(links: List<TableLink>, onSelect: (TableLink) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = cardSpacing),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        links.forEach { link ->
            FilterChip(
                selected = link.isOpen,
                onClick = { onSelect(link) },
                label = { Text(link.label) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = colors.primaryContainer,
                    selectedLabelColor = colors.onPrimaryContainer,
                ),
            )
        }
    }
}

/** Calls [onStep] with 1 after a swipe to the left and -1 after one to the right. Only for fingers, as in the tips. */
@Composable
private fun Modifier.onSwipe(enabled: Boolean, onStep: (Int) -> Unit): Modifier {
    val step by rememberUpdatedState(onStep)
    if (!enabled) return this
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (down.type != PointerType.Touch) return@awaitEachGesture
            var distance = 0f
            val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                change.consume()
                distance = over
            } ?: return@awaitEachGesture
            val finished = horizontalDrag(start.id) {
                distance += it.position.x - it.previousPosition.x
                it.consume()
            }
            if (finished && distance.absoluteValue >= minSwipe.toPx()) step(if (distance < 0) 1 else -1)
        }
    }
}
