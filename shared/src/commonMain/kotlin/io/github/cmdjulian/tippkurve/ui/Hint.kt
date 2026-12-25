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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import io.github.cmdjulian.tippkurve.extraColors
import kotlinx.coroutines.launch

/** Marks a label that [Hint] explains. */
internal const val HINT_MARK = " ⓘ"

/** Explains [content] when the mouse rests on it, and on a tap for touch screens. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Hint(text: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    // Stays until the mouse leaves or the user taps elsewhere, so there is enough time to read.
    val state = rememberTooltipState(isPersistent = true)
    val scope = rememberCoroutineScope()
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
        ) {
            val interactions = remember { MutableInteractionSource() }
            Box(
                Modifier.clickable(interactions, indication = null, onClickLabel = "Erklärung") { scope.launch { state.show() } },
                propagateMinConstraints = true,
            ) { content() }
        }
    }
}
