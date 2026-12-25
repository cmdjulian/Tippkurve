package io.github.cmdjulian.tippkurve.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.LocalThemeChoice
import io.github.cmdjulian.tippkurve.ThemeMode
import io.github.cmdjulian.tippkurve.extraColors

/** Switches between the light and the dark theme. */
@Composable
internal fun ThemeButton(modifier: Modifier = Modifier) {
    val choice = LocalThemeChoice.current
    val colors = MaterialTheme.colorScheme
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton(onClick = { expanded = true }) {
            // A half-filled circle, the usual sign for switching between light and dark.
            Canvas(Modifier.size(20.dp).semantics { contentDescription = "Design: ${choice.mode.title}" }) {
                drawArc(colors.primary, startAngle = 90f, sweepAngle = 180f, useCenter = true)
                drawCircle(colors.primary, radius = size.minDimension / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
            }
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }, containerColor = MaterialTheme.extraColors.menu) {
            ThemeMode.entries.forEach { mode ->
                val selected = mode == choice.mode
                DropdownMenuItem(
                    text = {
                        Text(
                            mode.title,
                            color = if (selected) colors.primary else colors.onSurface,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        expanded = false
                        choice.onSelect(mode)
                    },
                )
            }
        }
    }
}
