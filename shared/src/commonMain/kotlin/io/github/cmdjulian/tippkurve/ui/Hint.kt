package io.github.cmdjulian.tippkurve.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import io.github.cmdjulian.tippkurve.extraColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Marks a label that [Hint] explains. */
internal const val HINT_MARK = " ⓘ"

private const val HOVER_MILLIS = 500L
private const val TAP_MILLIS = 6000L

/**
 * Explains [content] while the mouse rests on it, and for some seconds after a tap or Enter, unless [onClick] is what
 * these do. With [isButton], [content] handles clicks itself.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Hint(
    text: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    isButton: Boolean = false,
    content: @Composable () -> Unit,
) {
    val state = rememberTooltipState(isPersistent = true)
    val scope = rememberCoroutineScope()
    var visit by remember { mutableStateOf<Job?>(null) }

    // Suspends for as long as the tooltip is visible, and hides it when cancelled.
    fun show(block: suspend () -> Unit) {
        visit?.cancel()
        visit = scope.launch { block() }
    }
    // TooltipBox wraps its content once more, so a weight or a width would get lost on it.
    Box(modifier, propagateMinConstraints = true) {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
            tooltip = {
                PlainTooltip(containerColor = MaterialTheme.extraColors.tooltip, contentColor = MaterialTheme.colorScheme.onSurface) {
                    Text(text, style = MaterialTheme.typography.bodySmall)
                }
            },
            state = state,
            // The one of Material keeps a persistent tooltip open after the mouse has left, and shows it on every Tab.
            enableUserInput = false,
        ) {
            val interactions = remember { MutableInteractionSource() }
            val clicks = Modifier.clickable(
                interactions,
                indication = null,
                onClickLabel = if (onClick == null) "Erklärung" else "Details",
            ) {
                if (onClick == null) {
                    show { withTimeoutOrNull(TAP_MILLIS) { state.show() } }
                } else {
                    visit?.cancel()
                    onClick()
                }
            }
            Box(
                Modifier
                    .pointerInput(state) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.changes.first().type != PointerType.Mouse) continue
                                when (event.type) {
                                    PointerEventType.Enter -> show {
                                        delay(HOVER_MILLIS)
                                        state.show()
                                    }

                                    PointerEventType.Exit, PointerEventType.Press -> visit?.cancel()
                                }
                            }
                        }
                    }
                    .then(if (isButton) Modifier else clicks),
                propagateMinConstraints = true,
            ) { content() }
        }
    }
}
