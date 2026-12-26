package io.github.cmdjulian.tippkurve.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.extraColors
import kotlin.math.roundToInt

/**
 * Reports the horizontal position, in pixels, that the user points at: by moving the mouse over the chart,
 * or by tapping it or swiping sideways. Vertical swipes still scroll the page.
 */
@Composable
internal fun Modifier.chartPointer(onPoint: (Float) -> Unit, onTap: (Float) -> Unit = onPoint, onExit: () -> Unit = {}): Modifier {
    val point by rememberUpdatedState(onPoint)
    val tap by rememberUpdatedState(onTap)
    val exit by rememberUpdatedState(onExit)
    return pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                val mouse = event.changes.firstOrNull()?.takeIf { it.type == PointerType.Mouse } ?: continue
                when (event.type) {
                    PointerEventType.Enter, PointerEventType.Move -> point(mouse.position.x)
                    PointerEventType.Exit -> exit()
                }
            }
        }
    }.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            if (down.type == PointerType.Mouse) return@awaitEachGesture
            val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
            if (drag != null) {
                point(drag.position.x)
                horizontalDrag(drag.id) {
                    point(it.position.x)
                    it.consume()
                }
            } else if (currentEvent.changes.none { it.pressed || it.isConsumed }) {
                tap(down.position.x)
            }
        }
    }
}

/** A box next to the position [anchor], in pixels, on whichever side has room for it. */
@Composable
internal fun ChartTooltip(anchor: Float, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        Modifier
            .layout { measurable, constraints ->
                val box = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                val gap = 12.dp.roundToPx()
                val right = anchor.roundToInt() + gap
                val x = if (right + box.width <= constraints.maxWidth) right else anchor.roundToInt() - gap - box.width
                layout(box.width, box.height) { box.place(x.coerceIn(0, maxOf(0, constraints.maxWidth - box.width)), 0) }
            }
            .shadow(6.dp, shape)
            .background(MaterialTheme.extraColors.tooltip, shape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
        content = content,
    )
}

/** Round values from [minimum] up to at most [maximum], such as 0, 50, 100. */
internal fun axisTicks(maximum: Int, minimum: Int = 0, maxSteps: Int = 5): List<Int> {
    val step = generateSequence(1) { it * 10 }.flatMap { sequenceOf(it, it * 2, it * 5) }.first { (maximum - minimum) / it <= maxSteps }
    return (0..maximum step step).filter { it >= minimum }
}
