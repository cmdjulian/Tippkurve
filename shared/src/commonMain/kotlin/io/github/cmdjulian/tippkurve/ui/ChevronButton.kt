package io.github.cmdjulian.tippkurve.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** In which direction a [Chevron] points, as its rotation in degrees. */
internal enum class ChevronDirection(val degrees: Float) { Right(0f), Down(90f), Left(180f), Up(270f) }

@Composable
internal fun Chevron(direction: ChevronDirection, color: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier.size(size)) {
        rotate(direction.degrees) {
            val path = Path().apply {
                moveTo(this@Canvas.size.width * 0.37f, this@Canvas.size.height * 0.2f)
                lineTo(this@Canvas.size.width * 0.67f, this@Canvas.size.height * 0.5f)
                lineTo(this@Canvas.size.width * 0.37f, this@Canvas.size.height * 0.8f)
            }
            drawPath(path, color, style = Stroke(this@Canvas.size.width * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** An arrow to the previous or next page. A null [onClick] means that there is none. */
@Composable
internal fun ChevronButton(
    direction: ChevronDirection,
    description: String,
    modifier: Modifier = Modifier,
    /** The shortcut without its prefix. */
    key: String? = null,
    onClick: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    Hint(withShortcut(description, key), isButton = true) {
        IconButton(onClick = onClick ?: {}, modifier = modifier.semantics { contentDescription = description }, enabled = onClick != null) {
            Chevron(direction, if (onClick != null) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.35f))
        }
    }
}
