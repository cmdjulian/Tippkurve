package io.github.cmdjulian.tippkurve.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.kicktipp.FieldKind
import io.github.cmdjulian.tippkurve.kicktipp.FormField
import io.github.cmdjulian.tippkurve.ui.Chevron
import io.github.cmdjulian.tippkurve.ui.ChevronDirection
import io.github.cmdjulian.tippkurve.ui.LocalKeyboardScroll
import io.github.cmdjulian.tippkurve.ui.Menu
import io.github.cmdjulian.tippkurve.ui.isShortcut

private const val MULTILINE_LINES = 5

/** Up to this length, a text fits next to its question. */
private const val SHORT_TEXT = 12

internal val FormField.isShort: Boolean get() = kind == FieldKind.Text && (isNumber || (maxLength ?: Int.MAX_VALUE) <= SHORT_TEXT)

@Composable
internal fun adminSwitchColors() = SwitchDefaults.colors(
    checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
    checkedThumbColor = MaterialTheme.colorScheme.onPrimaryContainer,
)

/** The control for [field] without its label, or for a single [option] of it. */
@Composable
internal fun AdminControl(
    field: FormField,
    values: List<String>,
    label: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    option: String? = null,
    onChange: (List<String>) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    when (field.kind) {
        FieldKind.Checkbox -> {
            val value = option ?: field.options.firstOrNull()?.value ?: "on"
            Switch(
                checked = value in values,
                onCheckedChange = { onChange(if (it) values + value else values - value) },
                modifier = modifier.semantics { contentDescription = label },
                enabled = enabled,
                colors = adminSwitchColors(),
            )
        }

        FieldKind.Radio -> if (option != null) {
            RadioButton(
                selected = option in values,
                onClick = { onChange(listOf(option)) },
                modifier = modifier.semantics { contentDescription = label },
                enabled = enabled,
                colors = RadioButtonDefaults.colors(selectedColor = colors.primary),
            )
        }

        FieldKind.Select -> AdminPicker(field, values.firstOrNull(), label, enabled, modifier) { onChange(listOf(it)) }

        FieldKind.Text, FieldKind.Multiline -> AdminTextField(field, values.firstOrNull().orEmpty(), label, enabled, modifier) { onChange(listOf(it)) }
    }
}

@Composable
private fun AdminPicker(field: FormField, value: String?, label: String, enabled: Boolean, modifier: Modifier, onSelect: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var isOpen by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Box(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.onSurfaceVariant, shape)
                .clickable(enabled = enabled, onClickLabel = label, role = Role.DropdownList) { isOpen = true }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                field.options.find { it.value == value }?.text?.ifEmpty { null } ?: "–",
                Modifier.weight(1f),
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Chevron(ChevronDirection.Down, colors.primary, size = 14.dp)
        }
        Menu(isOpen, onDismiss = { isOpen = false }) {
            field.options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.text.ifEmpty { "–" }, fontWeight = if (option.value == value) FontWeight.Black else null) },
                    onClick = {
                        isOpen = false
                        onSelect(option.value)
                    },
                )
            }
        }
    }
}

@Composable
private fun AdminTextField(field: FormField, value: String, label: String, enabled: Boolean, modifier: Modifier, onChange: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val scroll = LocalKeyboardScroll.current
    val isMultiline = field.kind == FieldKind.Multiline
    var isFocused by remember { mutableStateOf(false) }

    fun onKey(event: KeyEvent): Boolean {
        val direction = when (event.key) {
            Key.Tab -> if (event.isShiftPressed) FocusDirection.Previous else FocusDirection.Next
            Key.DirectionUp -> FocusDirection.Up.takeIf { !isMultiline }
            Key.DirectionDown -> FocusDirection.Down.takeIf { !isMultiline }
            Key.Enter, Key.NumPadEnter -> FocusDirection.Next.takeIf { !isMultiline }
            else -> null
        }
        if (event.isShortcut || (direction == null && event.key != Key.Escape)) return false
        // Escape only leaves the field, and the next one the page.
        if (event.type == KeyEventType.KeyDown) if (direction == null) focusManager.clearFocus() else focusManager.moveFocus(direction)
        return true
    }

    val text = rememberTextFieldState(value)
    val currentValue by rememberUpdatedState(value)
    val currentOnChange by rememberUpdatedState(onChange)
    // What was typed comes back as the value a moment later, and must not replace what was typed since.
    val typed = remember { mutableStateOf<String?>(null) }
    LaunchedEffect(value, enabled) {
        if (value != typed.value && text.text.toString() != value) {
            typed.value = null
            text.setTextAndPlaceCursorAtEnd(value)
        }
    }
    LaunchedEffect(text) {
        snapshotFlow { text.text.toString() }.collect {
            if (it != currentValue) {
                typed.value = it
                currentOnChange(it)
            }
        }
    }
    BasicTextField(
        state = text,
        modifier = modifier
            .background(colors.surface, RoundedCornerShape(10.dp))
            .border(if (isFocused) 2.dp else 1.dp, if (isFocused) colors.onSurface else colors.onSurfaceVariant, RoundedCornerShape(10.dp))
            .pointerInput(scroll) {
                awaitPointerEventScope {
                    while (true) {
                        if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Release) scroll?.isTextFieldClick = true
                    }
                }
            }
            .onFocusChanged { isFocused = it.isFocused }
            .onPreviewKeyEvent { onKey(it) }
            .semantics { contentDescription = label },
        enabled = enabled,
        inputTransformation = {
            val isTooLong = length > (field.maxLength ?: Int.MAX_VALUE) && length > originalText.length
            if (isTooLong || (field.isNumber && !asCharSequence().all { it in "0123456789-,." })) revertAllChanges()
        },
        lineLimits = if (isMultiline) TextFieldLineLimits.MultiLine(MULTILINE_LINES) else TextFieldLineLimits.SingleLine,
        textStyle = MaterialTheme.typography.bodyLarge.copy(
            color = if (enabled) colors.onSurface else colors.onSurfaceVariant,
            fontWeight = FontWeight.Bold,
            textAlign = if (field.isShort) TextAlign.Center else TextAlign.Start,
        ),
        keyboardOptions = KeyboardOptions(
            keyboardType = if (field.isNumber || (field.isShort && value.toIntOrNull() != null)) KeyboardType.Number else KeyboardType.Text,
            imeAction = if (isMultiline) ImeAction.Default else ImeAction.Next,
        ),
        cursorBrush = SolidColor(colors.primary),
        decorator = { inner -> Box(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) { inner() } },
    )
}
