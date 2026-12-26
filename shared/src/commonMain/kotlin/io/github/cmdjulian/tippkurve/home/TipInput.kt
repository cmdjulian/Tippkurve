package io.github.cmdjulian.tippkurve.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.selectAll
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.kicktipp.OwnTip
import io.github.cmdjulian.tippkurve.save.SaveStatus
import io.github.cmdjulian.tippkurve.save.SaveStatusLine
import io.github.cmdjulian.tippkurve.ui.LocalKeyboardScroll
import io.github.cmdjulian.tippkurve.ui.isShortcut

private const val MAX_DIGITS = 2

/** The two fields for a tip that can still be changed. */
@Composable
internal fun TipInput(
    tip: OwnTip,
    draft: TipDraft?,
    status: SaveStatus?,
    onChange: (TipDraft) -> Unit,
    onSave: () -> Unit,
    /** Whether the first field has the focus from the start. */
    autoFocus: Boolean = false,
    /** For the arrow keys at the outer ends, with -1 for left and 1 for right. Null moves the focus to the next card. */
    onLeave: ((Int) -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val current = draft ?: TipDraft(tip.tip?.home?.toString().orEmpty(), tip.tip?.away?.toString().orEmpty())
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SaveStatusLine(
            status = status.takeUnless { draft != null && draft.score == null && !draft.isEmpty },
            isDeletion = draft?.isEmpty ?: (tip.tip == null),
            onRetry = onSave,
            modifier = Modifier.weight(1f),
        ) {
            val isOpen = draft != null || tip.tip == null
            Text(
                if (draft != null) {
                    "Noch unvollständig"
                } else if (isOpen) {
                    "Noch nicht getippt"
                } else {
                    "Dein Tipp"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (isOpen) colors.primary else colors.onSurfaceVariant,
            )
        }
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { if (autoFocus) focus.requestFocus() }
        // On its own, there is no card to skip.
        val outerSteps = if (onLeave == null) 2 else 1
        // Tab skips the card around the next fields, so that all tips can be typed in one go.
        GoalsField(
            current.home,
            "Tore ${tip.home}",
            stepsBack = outerSteps,
            stepsForward = 1,
            onSave,
            Modifier.focusRequester(focus),
            onLeft = onLeave?.let { { it(-1) } },
        ) {
            onChange(current.copy(home = it))
        }
        Text(":", fontWeight = FontWeight.Black)
        GoalsField(
            current.away,
            "Tore ${tip.away}",
            stepsBack = 1,
            stepsForward = outerSteps,
            onSave,
            onRight = onLeave?.let { { it(1) } },
        ) {
            onChange(current.copy(away = it))
        }
    }
}

@Composable
private fun GoalsField(
    text: String,
    description: String,
    stepsBack: Int,
    stepsForward: Int,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
    onLeft: (() -> Unit)? = null,
    onRight: (() -> Unit)? = null,
    onChange: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val scroll = LocalKeyboardScroll.current
    val field = rememberTextFieldState(text)
    var isFocused by remember { mutableStateOf(false) }
    val currentText by rememberUpdatedState(text)
    val currentOnChange by rememberUpdatedState(onChange)
    LaunchedEffect(text) { if (field.text.toString() != text) field.setTextAndPlaceCursorAtEnd(text) }
    LaunchedEffect(field) {
        snapshotFlow { field.text.toString() }.collect { if (it != currentText) currentOnChange(it) }
    }
    var clicks by remember { mutableIntStateOf(0) }
    // Typing replaces the old number.
    LaunchedEffect(isFocused, clicks) {
        withFrameNanos { } // A click still moves the cursor after the field got the focus.
        if (isFocused) field.edit { selectAll() }
    }

    fun move(direction: FocusDirection, steps: Int = 1): Boolean {
        repeat(steps) { focusManager.moveFocus(direction) }
        return true
    }

    fun onKey(event: KeyEvent): Boolean {
        val isUsed = event.key in setOf(
            Key.Tab,
            Key.Enter,
            Key.NumPadEnter,
            Key.Escape,
            Key.DirectionLeft,
            Key.DirectionRight,
            Key.DirectionUp,
            Key.DirectionDown,
        )
        if (!isUsed || event.isShortcut) return false
        if (event.type != KeyEventType.KeyDown) return true
        return when (event.key) {
            Key.Tab -> if (event.isShiftPressed) move(FocusDirection.Previous, stepsBack) else move(FocusDirection.Next, stepsForward)
            Key.DirectionLeft -> if (onLeft != null) true.also { onLeft() } else move(FocusDirection.Left)
            Key.DirectionRight -> if (onRight != null) true.also { onRight() } else move(FocusDirection.Right)
            Key.DirectionUp -> move(FocusDirection.Up)
            Key.DirectionDown -> move(FocusDirection.Down)
            Key.Escape -> true.also { focusManager.clearFocus() }
            else -> true.also { onSave() }
        }
    }

    val border = when {
        isFocused -> colors.onSurface
        text.isEmpty() -> colors.primary
        else -> colors.onSurfaceVariant
    }
    BasicTextField(
        state = field,
        modifier = modifier
            .size(width = 48.dp, height = 40.dp)
            .background(colors.surface, RoundedCornerShape(10.dp))
            .border(if (isFocused) 2.dp else 1.dp, border, RoundedCornerShape(10.dp))
            .pointerInput(scroll) {
                awaitPointerEventScope {
                    while (true) {
                        if (awaitPointerEvent(PointerEventPass.Initial).type != PointerEventType.Release) continue
                        scroll?.isTextFieldClick = true
                        clicks++
                    }
                }
            }
            .onFocusChanged { isFocused = it.isFocused }
            .onPreviewKeyEvent { onKey(it) }
            .semantics { contentDescription = description },
        inputTransformation = { if (length > MAX_DIGITS || !asCharSequence().all { it in '0'..'9' }) revertAllChanges() },
        textStyle = MaterialTheme.typography.titleMedium.copy(
            color = colors.onSurface,
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.Black,
        ),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
        onKeyboardAction = { move(FocusDirection.Next, stepsForward) },
        lineLimits = TextFieldLineLimits.SingleLine,
        cursorBrush = SolidColor(colors.primary),
        decorator = { inner -> Box(contentAlignment = Alignment.Center) { inner() } },
    )
}
