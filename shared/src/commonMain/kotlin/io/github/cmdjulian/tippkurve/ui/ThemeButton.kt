package io.github.cmdjulian.tippkurve.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.LocalThemeChoice
import io.github.cmdjulian.tippkurve.ThemeMode

private val ThemeMode.icon: AppIcon
    get() = when (this) {
        ThemeMode.System -> AppIcon.Automatic
        ThemeMode.Light -> AppIcon.Sun
        ThemeMode.Dark -> AppIcon.Moon
    }

/** Switches between the light and the dark theme. */
@Composable
internal fun ThemeButton(modifier: Modifier = Modifier) {
    val mode = LocalThemeChoice.current.mode
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        ActionIcon(mode.icon, "Design: ${mode.title}") { expanded = true }
        Menu(expanded, onDismiss = { expanded = false }) {
            ThemeChoices(Modifier.padding(horizontal = 8.dp)) { expanded = false }
        }
    }
}

/** All themes as icons next to each other. */
@Composable
internal fun ThemeChoices(modifier: Modifier = Modifier, onSelected: () -> Unit = {}) {
    val choice = LocalThemeChoice.current
    val colors = MaterialTheme.colorScheme
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        ThemeMode.entries.forEach { mode ->
            val selected = mode == choice.mode
            ActionIcon(
                mode.icon,
                mode.title,
                Modifier.background(if (selected) colors.primaryContainer else Color.Transparent, CircleShape),
                color = if (selected) colors.onPrimaryContainer else colors.onSurface,
            ) {
                onSelected()
                choice.onSelect(mode)
            }
        }
    }
}
