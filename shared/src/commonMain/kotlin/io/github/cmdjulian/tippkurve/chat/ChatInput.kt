package io.github.cmdjulian.tippkurve.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.home.cardSpacing
import io.github.cmdjulian.tippkurve.ui.ActionIcon
import io.github.cmdjulian.tippkurve.ui.AppIcon
import io.github.cmdjulian.tippkurve.ui.LocalKeyboardScroll
import io.github.cmdjulian.tippkurve.ui.isShortcut
import io.github.cmdjulian.tippkurve.ui.shortcutPrefix
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

private const val MAX_LINES = 6

/** Writes a message. Enter sends it where people have a real keyboard. */
@Composable
internal fun ChatInput(draft: TextFieldState, isSending: Boolean, failure: String?, autoFocus: Boolean, onType: () -> Unit, onSend: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val scroll = LocalKeyboardScroll.current
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    var isFocused by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (autoFocus) focus.requestFocus() }
    LaunchedEffect(draft) { snapshotFlow { draft.text.toString() }.drop(1).collect { onType() } }
    DisposableEffect(scroll) { onDispose { scroll?.isTyping = false } }

    fun onKey(event: KeyEvent): Boolean {
        if (event.isShortcut || event.isAltPressed) return false
        val action: () -> Unit = when (event.key) {
            Key.Enter, Key.NumPadEnter -> if (shortcutPrefix != null && !event.isShiftPressed) onSend else return false

            // A tab in a message is of no use.
            Key.Tab -> {
                { focusManager.moveFocus(if (event.isShiftPressed) FocusDirection.Previous else FocusDirection.Next) }
            }

            Key.Escape -> {
                { focusManager.clearFocus() }
            }

            Key.PageUp, Key.PageDown -> {
                { scope.launch { scroll?.scrollPage(down = event.key == Key.PageDown) } }
            }

            else -> return false
        }
        if (event.type == KeyEventType.KeyDown) action()
        return true
    }

    Column(Modifier.padding(start = cardSpacing, end = 4.dp, top = 4.dp, bottom = 8.dp)) {
        if (failure != null) {
            Text(
                failure,
                Modifier.padding(start = 4.dp, end = 8.dp, bottom = 6.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.secondary,
            )
        }
        // The button must not take the focus away, which would close the keyboard of a phone.
        val keepsFocus = Modifier.pointerInput(scroll) {
            awaitPointerEventScope {
                while (true) if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Release) scroll?.isTextFieldClick = true
            }
        }
        Row(keepsFocus, verticalAlignment = Alignment.Bottom) {
            val shape = RoundedCornerShape(22.dp)
            BasicTextField(
                state = draft,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .background(colors.surfaceVariant, shape)
                    .border(if (isFocused) 2.dp else 1.dp, if (isFocused) colors.onSurface else colors.outline, shape)
                    .focusRequester(focus)
                    .onFocusChanged {
                        isFocused = it.isFocused
                        scroll?.isTyping = it.isFocused
                    }
                    .onPreviewKeyEvent { onKey(it) }
                    .semantics { contentDescription = "Nachricht" },
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = MAX_LINES),
                cursorBrush = SolidColor(colors.primary),
                decorator = { inner ->
                    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), contentAlignment = Alignment.CenterStart) {
                        if (draft.text.isEmpty()) Text("Nachricht schreiben", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
                        inner()
                    }
                },
            )
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                if (isSending) {
                    CircularProgressIndicator(
                        Modifier.size(20.dp).semantics { contentDescription = "Wird gesendet" },
                        color = colors.primary,
                        strokeWidth = 2.dp,
                    )
                } else {
                    ActionIcon(AppIcon.Send, "Senden", enabled = draft.text.isNotBlank()) {
                        onSend()
                        focus.requestFocus()
                    }
                }
            }
        }
    }
}
