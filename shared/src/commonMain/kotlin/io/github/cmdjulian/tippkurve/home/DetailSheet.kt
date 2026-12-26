package io.github.cmdjulian.tippkurve.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.ui.ChevronButton
import io.github.cmdjulian.tippkurve.ui.ChevronDirection
import io.github.cmdjulian.tippkurve.ui.KeyboardScroll
import io.github.cmdjulian.tippkurve.ui.LocalKeyboardScroll
import io.github.cmdjulian.tippkurve.ui.TippedMark
import io.github.cmdjulian.tippkurve.ui.keyNavigation

internal data class DetailRow(
    val name: String,
    val isMe: Boolean,
    val answer: String,
    val points: String,
    val totalPoints: Int,
    /** Whether there is an answer at all, while Kicktipp hides it. Null if that is unknown or no longer matters. */
    val hiddenAnswer: Boolean? = null,
)

internal fun pointsText(points: Int?): String = when {
    points == null -> "–"
    points > 0 -> "+$points"
    else -> "0"
}

/**
 * Opens over the screen with [title] always in view. [onPrevious] and [onNext] lead to its neighbors, also with the arrow
 * keys, and are null at the ends. [input] stays in view as well.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BottomSheet(
    title: String,
    subtitle: String,
    onDismiss: () -> Unit,
    onPrevious: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null,
    input: (@Composable () -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        // Half open, the keyboard could not reach the end of the list.
        sheetState = rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)),
        containerColor = colors.surfaceVariant,
        contentColor = colors.onSurface,
    ) {
        val scroll = remember { KeyboardScroll() }
        val list = rememberLazyListState().also { scroll.content = it }
        val density = LocalDensity.current
        // Otherwise the sheet would shrink and grow again while the next page loads.
        var height by remember { mutableStateOf(0.dp) }
        val canStep = onPrevious != null || onNext != null
        LaunchedEffect(title) { list.scrollToItem(0) }
        CompositionLocalProvider(LocalKeyboardScroll provides scroll) {
            Column(
                Modifier
                    .keyNavigation(scroll) { event ->
                        when (event.key) {
                            Key.Escape -> onDismiss()
                            Key.DirectionLeft -> if (canStep) onPrevious?.invoke() else return@keyNavigation false
                            Key.DirectionRight -> if (canStep) onNext?.invoke() else return@keyNavigation false
                            else -> return@keyNavigation false
                        }
                        true
                    }
                    .heightIn(min = height)
                    .onSizeChanged { height = with(density) { it.height.toDp() } },
            ) {
                Row(Modifier.padding(start = 20.dp, end = if (canStep) 8.dp else 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                        Text(subtitle, color = colors.onSurfaceVariant)
                    }
                    if (canStep) {
                        // The arrow keys do the same, and Tab gets to the content faster.
                        val noFocus = Modifier.focusProperties { canFocus = false }
                        ChevronButton(ChevronDirection.Left, "Zurück", noFocus, onClick = onPrevious)
                        ChevronButton(ChevronDirection.Right, "Weiter", noFocus, onClick = onNext)
                    }
                }
                if (input != null) Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp)) { input() }
                LazyColumn(
                    Modifier.padding(top = 16.dp).weight(1f, fill = false),
                    state = list,
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
                    content = content,
                )
            }
        }
    }
}

/** What everybody in the group answered to one match or bonus question. */
@Composable
internal fun DetailSheet(
    title: String,
    subtitle: String,
    rows: List<DetailRow>,
    pointsTitle: String = "Punkte",
    onDismiss: () -> Unit,
    onPrevious: (() -> Unit)?,
    onNext: (() -> Unit)?,
    /** Where the user can change the own answer. */
    input: (@Composable () -> Unit)? = null,
    /** Between the title and the answers. */
    details: @Composable () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    BottomSheet(title, subtitle, onDismiss, onPrevious, onNext, input) {
        item { details() }
        item { SheetLine("Name", "Tipp", pointsTitle, "Gesamt", isMe = false, isHeader = true) }
        items(rows) { row ->
            HorizontalDivider(color = colors.onSurfaceVariant.copy(alpha = 0.2f))
            SheetLine(
                name = row.name,
                answer = row.answer.ifEmpty { "–" },
                points = row.points,
                total = "${row.totalPoints}",
                isMe = row.isMe,
                hiddenAnswer = row.hiddenAnswer.takeIf { row.answer.isEmpty() },
            )
        }
    }
}

@Composable
private fun SheetLine(name: String, answer: String, points: String, total: String, isMe: Boolean, isHeader: Boolean = false, hiddenAnswer: Boolean? = null) {
    val colors = MaterialTheme.colorScheme
    val style = if (isHeader) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyLarge
    val muted = colors.onSurfaceVariant
    Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            name,
            Modifier.weight(1f),
            style = style,
            color = if (isMe) {
                colors.primary
            } else if (isHeader) {
                muted
            } else {
                colors.onSurface
            },
            fontWeight = if (isMe) FontWeight.Black else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Box(Modifier.weight(1f).padding(horizontal = 6.dp)) {
            if (hiddenAnswer != null) {
                TippedMark(hiddenAnswer)
            } else {
                Text(answer, style = style, color = if (isHeader) muted else colors.onSurface)
            }
        }
        Text(
            points,
            Modifier.width(64.dp),
            style = style,
            color = if (points.startsWith("+")) colors.secondary else muted,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.End,
        )
        Text(total, Modifier.width(56.dp), style = style, color = muted, textAlign = TextAlign.End)
    }
}
