package io.github.cmdjulian.tippkurve

import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val TippkurveColors = darkColorScheme(
    primary = Color(0xFFFF5A3D),
    onPrimary = Color(0xFF3A0500),
    primaryContainer = Color(0xFFC01C00),
    onPrimaryContainer = Color.White,
    secondary = Color(0xFFFFC857),
    tertiary = Color(0xFFE8D5D0),
    background = Color(0xFF180A08),
    onBackground = Color(0xFFFBEFEC),
    surface = Color(0xFF180A08),
    onSurface = Color(0xFFFBEFEC),
    surfaceVariant = Color(0xFF321814),
    onSurfaceVariant = Color(0xFFC9ADA7),
)

/** Filled buttons use the deep brand red, while the lighter `primary` stays readable as text and lines. */
@Composable
internal fun brandButtonColors(): ButtonColors = ButtonDefaults.buttonColors(
    containerColor = MaterialTheme.colorScheme.primaryContainer,
    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
)

@Composable
internal fun TippkurveTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = TippkurveColors, content = content)
}
