package io.github.cmdjulian.tippkurve.save

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.extraColors
import io.github.cmdjulian.tippkurve.ui.AppIcon
import io.github.cmdjulian.tippkurve.ui.AppIconImage

/** The progress of saving on a card, or [idle] if there is nothing to report. */
@Composable
internal fun SaveStatusLine(
    status: SaveStatus?,
    isDeletion: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    idle: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodyMedium
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        when (status) {
            null -> idle()

            is SaveStatus.Waiting -> {
                Countdown(status.change)
                Text(if (isDeletion) "Löscht gleich" else "Speichert gleich", style = style, color = colors.onSurfaceVariant)
            }

            SaveStatus.Saving -> {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Text(if (isDeletion) "Löscht …" else "Speichert …", style = style, color = colors.onSurfaceVariant)
            }

            SaveStatus.Saved -> Text(
                if (isDeletion) "✓ Gelöscht" else "✓ Gespeichert",
                style = style,
                color = MaterialTheme.extraColors.gain,
                fontWeight = FontWeight.Bold,
            )

            is SaveStatus.Failed -> Row(
                Modifier.clickable(onClickLabel = "Noch einmal versuchen", onClick = onRetry),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AppIconImage(AppIcon.Refresh, colors.primary, size = 18.dp)
                Text(status.message, style = MaterialTheme.typography.labelMedium, color = colors.primary)
            }
        }
    }
}

/** A ring that runs out until the tip is saved. */
@Composable
private fun Countdown(change: Int) {
    val colors = MaterialTheme.colorScheme
    val remaining = remember(change) { Animatable(1f) }
    LaunchedEffect(change) { remaining.animateTo(0f, tween(AutoSaver.COOLDOWN_MILLIS.toInt(), easing = LinearEasing)) }
    Canvas(Modifier.size(16.dp)) {
        val stroke = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round)
        val inset = stroke.width / 2
        val area = Size(size.width - stroke.width, size.height - stroke.width)
        drawArc(colors.onSurfaceVariant.copy(alpha = 0.25f), 0f, 360f, useCenter = false, Offset(inset, inset), area, style = stroke)
        drawArc(colors.primary, -90f, 360f * remaining.value, useCenter = false, Offset(inset, inset), area, style = stroke)
    }
}
