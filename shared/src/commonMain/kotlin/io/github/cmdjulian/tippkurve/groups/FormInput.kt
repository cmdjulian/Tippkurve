package io.github.cmdjulian.tippkurve.groups

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.extraColors
import io.github.cmdjulian.tippkurve.kicktipp.FieldKind
import io.github.cmdjulian.tippkurve.kicktipp.FieldOption
import io.github.cmdjulian.tippkurve.kicktipp.FormField
import io.github.cmdjulian.tippkurve.ui.Chevron
import io.github.cmdjulian.tippkurve.ui.ChevronDirection
import io.github.cmdjulian.tippkurve.ui.LocalKeyboardScroll
import io.github.cmdjulian.tippkurve.ui.Menu
import io.github.cmdjulian.tippkurve.ui.isShortcut

private val inputShape = RoundedCornerShape(10.dp)

/** Any question of a form. [label] and [help] replace the words of Kicktipp. */
@Composable
internal fun FormFieldInput(
    field: FormField,
    values: List<String>,
    error: String?,
    enabled: Boolean,
    onChange: (List<String>) -> Unit,
    onEnter: () -> Unit,
    label: String = field.label.ifEmpty { "Angabe" },
    help: String = field.help,
) {
    Labelled(label, help, error) {
        when (field.kind) {
            FieldKind.Text, FieldKind.Multiline -> TextInput(
                text = values.firstOrNull().orEmpty(),
                description = label,
                enabled = enabled,
                hasError = error != null,
                maxLength = field.maxLength,
                isNumber = field.isNumber,
                isMultiline = field.kind == FieldKind.Multiline,
                onEnter = onEnter,
            ) { onChange(listOf(it)) }

            FieldKind.Select -> Picker(field.options.find { it.value == values.firstOrNull() }?.text.orEmpty(), enabled) { close ->
                field.options.forEach { PickerItem(it.text, it.value == values.firstOrNull()) { close { onChange(listOf(it.value)) } } }
            }

            FieldKind.Radio -> field.options.forEach { option ->
                OptionRow(option, Role.RadioButton, enabled, { RadioButton(option.value in values, onClick = null, enabled = enabled) }) {
                    onChange(listOf(option.value))
                }
            }

            FieldKind.Checkbox -> field.options.forEach { option ->
                val isChecked = option.value in values
                OptionRow(option, Role.Checkbox, enabled, { Checkbox(isChecked, onCheckedChange = null, enabled = enabled) }) {
                    onChange(if (isChecked) values - option.value else values + option.value)
                }
            }
        }
    }
}

/** A question with whatever belongs to its answer in [content], and [error] or [help] below. */
@Composable
internal fun Labelled(label: String, help: String, error: String?, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        content()
        if (error != null) Text(error, style = MaterialTheme.typography.bodySmall, color = colors.primary, fontWeight = FontWeight.Bold)
        if (help.isNotEmpty()) Text(help, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun OptionRow(option: FieldOption, role: Role, enabled: Boolean, mark: @Composable () -> Unit, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(inputShape).clickable(enabled, role = role, onClick = onClick).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        mark()
        Column(Modifier.weight(1f).padding(top = 1.dp)) {
            Text(option.text.ifEmpty { "Ja" })
            if (option.help.isNotEmpty()) {
                Text(option.help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** A field that opens a menu. [items] get a function that closes it before it does something. */
@Composable
internal fun Picker(text: String, enabled: Boolean, items: @Composable (close: (() -> Unit) -> Unit) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var expanded by remember { mutableStateOf(false) }
    var width by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    Box(Modifier.onSizeChanged { width = with(density) { it.width.toDp() } }) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(inputShape)
                .background(colors.surface)
                .border(1.dp, colors.onSurfaceVariant, inputShape)
                .clickable(enabled, role = Role.DropdownList) { expanded = true }
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text.ifEmpty { "Auswählen" }, Modifier.weight(1f), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Chevron(ChevronDirection.Down, colors.primary, size = 14.dp)
        }
        // Without a border it would melt into the dialog, which is as white as the menu in the light theme.
        Menu(expanded, onDismiss = { expanded = false }, border = BorderStroke(1.dp, MaterialTheme.extraColors.cardBorder)) {
            // A long list would otherwise cover the whole window.
            Column(Modifier.width(width).heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                items { action ->
                    expanded = false
                    action()
                }
            }
        }
    }
}

@Composable
internal fun PickerItem(text: String, isSelected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(text, fontWeight = if (isSelected) FontWeight.Black else null) }, onClick = onClick)
}

@Composable
internal fun TextInput(
    text: String,
    description: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    placeholder: String = "",
    hasError: Boolean = false,
    maxLength: Int? = null,
    isNumber: Boolean = false,
    isMultiline: Boolean = false,
    imeAction: ImeAction = ImeAction.Done,
    onEnter: () -> Unit,
    trailing: @Composable () -> Unit = {},
    onChange: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val scroll = LocalKeyboardScroll.current
    val field = rememberTextFieldState(text)
    var isFocused by remember { mutableStateOf(false) }
    val currentOnChange by rememberUpdatedState(onChange)
    // What was typed comes back as [text] a little later. It must not replace what was typed since then.
    val typed = remember { ArrayDeque<String>() }
    var known by remember { mutableStateOf(text) }
    LaunchedEffect(text) {
        val echo = typed.indexOf(text)
        if (echo >= 0) {
            repeat(echo + 1) { typed.removeFirst() }
        } else if (known != text) {
            typed.clear()
            known = text
            field.setTextAndPlaceCursorAtEnd(text)
        }
    }
    LaunchedEffect(field) {
        snapshotFlow { field.text.toString() }.collect {
            if (it != known) {
                known = it
                typed.addLast(it)
                currentOnChange(it)
            }
        }
    }
    var isEnterDown by remember { mutableStateOf(false) }

    fun onKey(event: KeyEvent): Boolean {
        val isUsed = event.key == Key.Tab || event.key == Key.Escape ||
            (!isMultiline && event.key in setOf(Key.Enter, Key.NumPadEnter, Key.DirectionUp, Key.DirectionDown))
        if (!isUsed || event.isShortcut) return false
        val isEnter = event.key == Key.Enter || event.key == Key.NumPadEnter
        if (event.type != KeyEventType.KeyDown) {
            // Not before the key is released. Held a little longer, it would also press the button that asks for a confirmation.
            if (isEnter && isEnterDown) {
                isEnterDown = false
                onEnter()
            }
            return true
        }
        when (event.key) {
            Key.Tab -> focusManager.moveFocus(if (event.isShiftPressed) FocusDirection.Previous else FocusDirection.Next)
            Key.DirectionUp -> focusManager.moveFocus(FocusDirection.Up)
            Key.DirectionDown -> focusManager.moveFocus(FocusDirection.Down)
            Key.Escape -> focusManager.clearFocus()
            else -> isEnterDown = true
        }
        return true
    }

    val border = when {
        isFocused -> colors.onSurface
        hasError -> colors.primary
        else -> colors.onSurfaceVariant
    }
    BasicTextField(
        state = field,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface, inputShape)
            .border(if (isFocused || hasError) 2.dp else 1.dp, border, inputShape)
            .pointerInput(scroll) {
                awaitPointerEventScope {
                    while (true) {
                        // A click on something next to the text must not keep the focus here.
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Release) scroll?.isTextFieldClick = true
                    }
                }
            }
            .onFocusChanged { isFocused = it.isFocused }
            .onPreviewKeyEvent { onKey(it) }
            .semantics { contentDescription = description },
        inputTransformation = maxLength?.let { InputTransformation.maxLengthTrim(it) },
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = if (enabled) colors.onSurface else colors.onSurfaceVariant),
        keyboardOptions = KeyboardOptions(
            keyboardType = if (isNumber) KeyboardType.Number else KeyboardType.Text,
            imeAction = if (isMultiline) ImeAction.Default else imeAction,
        ),
        onKeyboardAction = if (isMultiline) null else ({ onEnter() }),
        lineLimits = if (isMultiline) TextFieldLineLimits.MultiLine(minHeightInLines = 3, maxHeightInLines = 8) else TextFieldLineLimits.SingleLine,
        cursorBrush = SolidColor(colors.primary),
        decorator = { inner ->
            Row(Modifier.heightIn(min = 46.dp).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).padding(top = 10.dp, bottom = 10.dp, end = 12.dp)) {
                    if (field.text.isEmpty()) Text(placeholder, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    inner()
                }
                trailing()
            }
        },
    )
}
