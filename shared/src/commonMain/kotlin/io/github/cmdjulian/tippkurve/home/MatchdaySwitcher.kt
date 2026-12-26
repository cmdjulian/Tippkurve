package io.github.cmdjulian.tippkurve.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.kicktipp.MatchdayNames
import io.github.cmdjulian.tippkurve.kicktipp.MatchdayOverview
import io.github.cmdjulian.tippkurve.ui.Chevron
import io.github.cmdjulian.tippkurve.ui.ChevronButton
import io.github.cmdjulian.tippkurve.ui.ChevronDirection
import io.github.cmdjulian.tippkurve.ui.Menu

private const val PICKER_COLUMNS = 6
private val titleWidth = 170.dp
private val pickerWidth = 284.dp

/** Leads to the matchdays before and after, and through its title to all others. */
@Composable
internal fun MatchdaySwitcher(
    overview: MatchdayOverview,
    /** The one that is up next. Null in archived seasons. */
    nextMatchday: Int?,
    pickerOpen: Boolean,
    onPickerOpen: (Boolean) -> Unit,
    onSelect: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val matchday = overview.matchday
    Row(
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChevronButton(ChevronDirection.Left, "Voriger Spieltag", key = "←", onClick = { onSelect(matchday - 1) }.takeIf { matchday > 1 })
        Box {
            // Wide enough for most titles, so that the arrows stay in place.
            TextButton(onClick = { onPickerOpen(true) }, Modifier.widthIn(min = titleWidth, max = 260.dp)) {
                Text(
                    overview.label,
                    Modifier.weight(1f, fill = false),
                    color = colors.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Chevron(ChevronDirection.Down, colors.primary, Modifier.padding(start = 6.dp), size = 14.dp)
            }
            Menu(pickerOpen, onDismiss = { onPickerOpen(false) }, offsetX = (titleWidth - pickerWidth) / 2) {
                MatchdayPicker(matchday, nextMatchday, overview.lastMatchday, MatchdayNames(overview.matchdayNames)) {
                    onPickerOpen(false)
                    if (it != matchday) onSelect(it)
                }
            }
        }
        ChevronButton(
            ChevronDirection.Right,
            "Nächster Spieltag",
            key = "→",
            onClick = { onSelect(matchday + 1) }.takeIf { matchday < overview.lastMatchday },
        )
    }
}

@Composable
private fun MatchdayPicker(selected: Int, next: Int?, last: Int, names: MatchdayNames, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        repeat(2) { withFrameNanos { } } // The menu itself takes the focus first.
        focus.requestFocus()
    }
    Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        (1..last).chunked(PICKER_COLUMNS).forEach { days ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                days.forEach { day ->
                    val isSelected = day == selected
                    val isNext = day == next
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) colors.primaryContainer else Color.Transparent)
                            .border(2.dp, if (isNext) colors.secondary else Color.Transparent, CircleShape)
                            .then(if (isSelected) Modifier.focusRequester(focus) else Modifier)
                            .selectable(isSelected) { onSelect(day) }
                            .semantics { contentDescription = names.of(day) + if (isNext) ", als Nächstes" else "" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "$day",
                            color = when {
                                isSelected -> colors.onPrimaryContainer
                                next != null && day > next -> colors.onSurfaceVariant
                                else -> colors.onSurface
                            },
                            fontWeight = if (isSelected || isNext) FontWeight.Black else FontWeight.Medium,
                        )
                    }
                }
            }
        }
        if (next != null) {
            Row(
                Modifier.padding(start = 4.dp, top = 6.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.size(12.dp).border(2.dp, colors.secondary, CircleShape))
                Text("Als Nächstes dran", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
        }
    }
}
