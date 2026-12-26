package io.github.cmdjulian.tippkurve.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.extraColors
import io.github.cmdjulian.tippkurve.home.Panel
import io.github.cmdjulian.tippkurve.kicktipp.FieldKind
import io.github.cmdjulian.tippkurve.kicktipp.FormField

private const val SHORT_HELP_LINES = 3

/** What a form needs from the page around it. [enabled] is false while it is being sent. */
internal class AdminFormState(
    val form: AdminBlock.Form,
    val drafts: Map<String, List<String>>,
    val errors: Map<String, String>,
    val enabled: Boolean,
    val onChange: (name: String, values: List<String>) -> Unit,
) {
    fun values(name: String) = form.valuesOf(name, drafts)

    fun isEnabled(field: FormField) = enabled && (field.isEnabled || form.followUps.any { it.second.name == field.name })
}

/** Several questions in one card, like the settings of a phone. [blocks] are only fields and what the page tells next to them. */
@Composable
internal fun AdminFieldsPanel(blocks: List<AdminBlock>, state: AdminFormState?) {
    Panel {
        blocks.forEachIndexed { index, block ->
            if (index > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.extraColors.cardBorder)
            when (block) {
                is AdminBlock.Field -> state?.let { AdminQuestionField(block, it) }

                is AdminBlock.Info -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(block.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(block.text.substringBefore('\n'), fontWeight = FontWeight.Bold)
                    block.text.substringAfter('\n', "").takeIf(String::isNotEmpty)?.let { LongText(it) }
                }

                else -> Unit
            }
        }
    }
}

@Composable
private fun AdminQuestionField(question: AdminBlock.Field, state: AdminFormState) {
    val field = state.form.field(question.name) ?: return
    val values = state.values(field.name)
    val isEnabled = state.isEnabled(field)
    val followUps = question.followUps.filter { state.form.isAsked(question, it, state.drafts) }
    val isSwitch = field.kind == FieldKind.Checkbox && field.options.size == 1
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (isSwitch || field.isShort) {
            Row(
                (
                    if (isSwitch) {
                        Modifier.clip(RoundedCornerShape(10.dp)).toggleable(values.isNotEmpty(), enabled = isEnabled, role = Role.Switch) {
                            state.onChange(field.name, if (it) listOf(field.options.single().value) else emptyList())
                        }
                    } else {
                        Modifier
                    }
                    ).fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                QuestionText(question, field, state, Modifier.weight(1f))
                if (isSwitch) {
                    Switch(values.isNotEmpty(), onCheckedChange = null, enabled = isEnabled, colors = adminSwitchColors())
                } else {
                    AdminControl(field, values, question.label, isEnabled, Modifier.width(88.dp)) { state.onChange(field.name, it) }
                }
            }
        } else {
            QuestionText(question, field, state, Modifier.fillMaxWidth().padding(top = 4.dp))
            when {
                field.kind == FieldKind.Radio || field.kind == FieldKind.Checkbox -> Options(question, field, values, isEnabled, state, followUps)
                else -> AdminControl(field, values, question.label, isEnabled, Modifier.fillMaxWidth()) { state.onChange(field.name, it) }
            }
        }
        if (field.kind != FieldKind.Radio) followUps.forEach { AdminQuestionField(it, state) }
    }
}

@Composable
private fun QuestionText(question: AdminBlock.Field, field: FormField, state: AdminFormState, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(question.label, Modifier.weight(1f, fill = false), fontWeight = FontWeight.Bold)
            if (field.name in state.drafts) {
                Box(Modifier.size(8.dp).background(colors.primary, CircleShape).semantics { contentDescription = "Geändert" })
            }
        }
        if (question.note.isNotEmpty()) Text(question.note, style = MaterialTheme.typography.bodyMedium)
        if (question.help.isNotEmpty()) LongText(question.help)
        state.errors[field.name]?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.error, fontWeight = FontWeight.Bold) }
    }
}

/** Every option with what Kicktipp explains about it, and below the chosen one what else it asks for. */
@Composable
private fun Options(
    question: AdminBlock.Field,
    field: FormField,
    values: List<String>,
    enabled: Boolean,
    state: AdminFormState,
    followUps: List<AdminBlock.Field>,
) {
    val isRadio = field.kind == FieldKind.Radio
    Column(Modifier.selectableGroup()) {
        field.options.forEach { option ->
            val isChosen = option.value in values
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .toggleable(isChosen, enabled = enabled, role = if (isRadio) Role.RadioButton else Role.Checkbox) {
                        state.onChange(
                            field.name,
                            if (isRadio) {
                                listOf(option.value)
                            } else if (it) {
                                values + option.value
                            } else {
                                values - option.value
                            },
                        )
                    }
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val red = MaterialTheme.colorScheme.primary
                if (isRadio) {
                    RadioButton(isChosen, onClick = null, enabled = enabled, colors = RadioButtonDefaults.colors(selectedColor = red))
                } else {
                    Checkbox(isChosen, onCheckedChange = null, enabled = enabled, colors = CheckboxDefaults.colors(checkedColor = red))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(option.text.ifEmpty { option.value }, fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Medium)
                    if (option.help.isNotEmpty()) LongText(option.help)
                }
            }
            if (isRadio) {
                followUps.filter { it.dependsOn == option.value }.forEach { followUp ->
                    val asked = state.form.field(followUp.name) ?: return@forEach
                    Column(Modifier.padding(start = 36.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        // It usually repeats the option.
                        if (followUp.label != option.text) Text(followUp.label, style = MaterialTheme.typography.bodyMedium)
                        AdminControl(asked, state.values(asked.name), followUp.label, state.isEnabled(asked), Modifier.widthIn(max = 320.dp).fillMaxWidth()) {
                            state.onChange(asked.name, it)
                        }
                        state.errors[asked.name]?.let { Text(it, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
}

/** Kicktipp explains a lot. The rest unfolds with a click. */
@Composable
internal fun LongText(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    var isOpen by remember(text) { mutableStateOf(false) }
    var isCut by remember(text) { mutableStateOf(false) }
    Text(
        if (isOpen) text else text.replace("\n", " "),
        if (isCut || isOpen) modifier.clickable(onClickLabel = if (isOpen) "Weniger" else "Ganz lesen") { isOpen = !isOpen } else modifier,
        style = MaterialTheme.typography.bodyMedium,
        color = color,
        maxLines = if (isOpen) Int.MAX_VALUE else SHORT_HELP_LINES,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (!isOpen) isCut = it.hasVisualOverflow },
    )
}
