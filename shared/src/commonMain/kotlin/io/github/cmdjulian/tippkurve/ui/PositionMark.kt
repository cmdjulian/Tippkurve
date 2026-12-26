package io.github.cmdjulian.tippkurve.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private class Metal(val face: Color, val edge: Color)

/** The same in both themes, with dark numbers on them. */
private val metals = listOf(
    Metal(Color(0xFFFFC857), Color(0xFFD9971E)),
    Metal(Color(0xFFD3DAE6), Color(0xFF98A3B8)),
    Metal(Color(0xFFE0A070), Color(0xFFB06A38)),
)
private val engraving = Color(0xFF2A1A05)

/** A medal for the first three places, and the plain number for all others. */
@Composable
internal fun PositionMark(position: Int, color: Color, modifier: Modifier = Modifier, ribbon: Boolean = false) {
    val metal = metals.getOrNull(position - 1)
    val ribbonColor = MaterialTheme.colorScheme.primaryContainer
    Box(
        modifier
            .size(if (ribbon) 28.dp else 24.dp)
            .clearAndSetSemantics { contentDescription = "Platz $position" }
            .drawBehind {
                if (metal == null) return@drawBehind
                val radius = 11.dp.toPx()
                val center = Offset(size.width / 2, if (ribbon) size.height - radius else size.height / 2)
                if (ribbon) {
                    listOf(-1, 1).forEach { side ->
                        val strip = Path().apply {
                            moveTo(center.x + side * 10.dp.toPx(), 0f)
                            lineTo(center.x + side * 3.dp.toPx(), 0f)
                            lineTo(center.x - side * 2.dp.toPx(), center.y)
                            lineTo(center.x + side * 5.dp.toPx(), center.y)
                            close()
                        }
                        drawPath(strip, ribbonColor)
                    }
                }
                drawCircle(metal.edge, radius, center)
                drawCircle(metal.face, radius - 2.dp.toPx(), center)
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (metal == null) "$position." else "$position",
            if (ribbon && metal != null) Modifier.offset(y = 3.dp) else Modifier,
            color = if (metal == null) color else engraving,
            fontWeight = FontWeight.Black,
            fontSize = if (metal == null) 14.sp else 12.sp,
            lineHeight = 14.sp,
            maxLines = 1,
            softWrap = false,
        )
    }
}
