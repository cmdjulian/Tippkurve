package io.github.cmdjulian.tippkurve.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.extraColors

/** A check mark if somebody has placed a tip that is still secret, and an empty circle if not. */
@Composable
internal fun TippedMark(tipped: Boolean, modifier: Modifier = Modifier, onRed: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val gain = if (onRed) colors.onPrimaryContainer else MaterialTheme.extraColors.gain
    val check = if (onRed) colors.primaryContainer else colors.surface
    val open = if (onRed) colors.onPrimaryContainer else colors.onSurfaceVariant
    Canvas(modifier.size(18.dp).semantics { contentDescription = if (tipped) "Hat getippt" else "Noch nicht getippt" }) {
        val stroke = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        if (tipped) {
            drawCircle(gain)
            val path = Path().apply {
                moveTo(size.width * 0.28f, size.height * 0.52f)
                lineTo(size.width * 0.44f, size.height * 0.68f)
                lineTo(size.width * 0.73f, size.height * 0.34f)
            }
            drawPath(path, check, style = stroke)
        } else {
            drawCircle(
                open.copy(alpha = 0.6f),
                radius = (size.minDimension - stroke.width) / 2,
                center = Offset(size.width / 2, size.height / 2),
                style = stroke,
            )
        }
    }
}
