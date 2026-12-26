package io.github.cmdjulian.tippkurve.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** A card in the middle of the window. Escape closes it, and so do the keys for which [closesWith] is true. */
@Composable
internal fun AppDialog(
    title: String,
    maxWidth: Dp,
    onDismiss: () -> Unit,
    closesWith: (KeyEvent) -> Boolean = { false },
    /** Comes first and returns true for the keys it used. */
    onKey: (KeyEvent) -> Boolean = { false },
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val scrollState = rememberScrollState()
        val scroll = remember { KeyboardScroll() }.also { it.content = scrollState }
        Surface(
            Modifier.padding(24.dp).widthIn(max = maxWidth),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(
                Modifier
                    .keyNavigation(scroll) { event ->
                        onKey(event) || (event.key == Key.Escape || closesWith(event)).also { if (it) onDismiss() }
                    }
                    .verticalScroll(scrollState)
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                    ActionIcon(AppIcon.Close, "Schließen", color = MaterialTheme.colorScheme.onSurfaceVariant, onClick = onDismiss)
                }
                CompositionLocalProvider(LocalKeyboardScroll provides scroll) { content() }
            }
        }
    }
}
