package io.github.cmdjulian.tippkurve.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import kotlin.math.exp

private const val MAX_SCALE = 16f
private const val STEP = 1.8f

/** Which part of a chart is visible, from left to right. All positions are shares, 0 is the start and 1 the end. */
internal class ChartZoom {
    var scale by mutableFloatStateOf(1f)
        private set
    var start by mutableFloatStateOf(0f)
        private set
    val end: Float get() = start + 1 / scale
    val isZoomed: Boolean get() = scale > 1f

    /** Where [position] of the whole chart is in the visible part. */
    fun toView(position: Float): Float = (position - start) * scale

    fun toChart(view: Float): Float = start + view / scale

    /** What is at [focus] in the visible part stays there. */
    fun zoomBy(factor: Float, focus: Float = 0.5f) {
        val position = toChart(focus)
        val zoomed = (scale * factor).coerceIn(1f, MAX_SCALE)
        // Otherwise zooming out by hand would hardly ever end at exactly the whole chart.
        scale = if (zoomed < 1.02f) 1f else zoomed
        moveTo(position - focus / scale)
    }

    /** By a share of the visible part. */
    fun panBy(distance: Float) = moveTo(start + distance / scale)

    fun reset() {
        scale = 1f
        start = 0f
    }

    /** Moves just as far as necessary to see [position]. */
    fun reveal(position: Float) {
        val margin = if (isZoomed) 0.05f / scale else 0f
        if (position < start + margin) {
            moveTo(position - margin)
        } else if (position > end - margin) {
            moveTo(position + margin - 1 / scale)
        }
    }

    fun zoomIn(focus: Float = 0.5f) = zoomBy(STEP, focus)

    fun zoomOut() = zoomBy(1 / STEP)

    /** Plus, minus and zero, like in a browser but without another key. */
    fun onKey(event: KeyEvent): Boolean {
        when {
            event.key == Key.Plus || event.key == Key.NumPadAdd || event.utf16CodePoint == '+'.code -> zoomIn()
            event.key == Key.Minus || event.key == Key.NumPadSubtract || event.utf16CodePoint == '-'.code -> zoomOut()
            event.key == Key.Zero || event.key == Key.NumPad0 -> reset()
            else -> return false
        }
        return true
    }

    private fun moveTo(position: Float) {
        start = position.coerceIn(0f, 1 - 1 / scale)
    }
}

/**
 * Two fingers, a pinch on the trackpad, or the mouse wheel with Ctrl or Cmd zoom into the chart. While it is zoomed,
 * two fingers, dragging with the mouse and scrolling sideways move it. Everything else, such as scrolling the page,
 * is left alone.
 *
 * @param inset the room at the left, in pixels, that does not belong to the chart itself
 */
@Composable
internal fun Modifier.chartZoom(zoom: ChartZoom, inset: Float = 0f): Modifier {
    val left by rememberUpdatedState(inset)
    return pointerInput(zoom) {
        fun share(x: Float) = ((x - left) / (size.width - left)).coerceIn(0f, 1f)
        fun pan(pixels: Float) = zoom.panBy(-pixels / (size.width - left))
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.first()
                when (event.type) {
                    PointerEventType.ScaleChange -> zoom.zoomBy(change.scaleFactor, share(change.position.x))

                    PointerEventType.Scroll -> {
                        val delta = change.scrollDelta
                        when {
                            event.keyboardModifiers.isCtrlPressed || event.keyboardModifiers.isMetaPressed ->
                                zoom.zoomBy(exp(-delta.y * 0.15f), share(change.position.x))

                            zoom.isZoomed && abs(delta.x) > abs(delta.y) -> pan(-delta.x * SCROLL_PIXELS * density)

                            else -> continue
                        }
                    }

                    PointerEventType.PanMove -> {
                        val offset = change.panOffset
                        if (!zoom.isZoomed || abs(offset.x) <= abs(offset.y)) continue
                        pan(-offset.x * density * SCROLL_PIXELS)
                    }

                    else -> continue
                }
                event.consume()
            }
        }
    }.pointerInput(zoom) {
        fun share(x: Float) = ((x - left) / (size.width - left)).coerceIn(0f, 1f)
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pressed = event.changes.filter { it.pressed && it.previousPressed }
                if (down.type == PointerType.Mouse) {
                    if (!event.buttons.isPrimaryPressed || !zoom.isZoomed || event.type != PointerEventType.Move) continue
                    zoom.panBy(-(pressed.firstOrNull() ?: continue).let { it.position.x - it.previousPosition.x } / (size.width - left))
                    event.consume()
                } else if (pressed.size >= 2) {
                    val (a, b) = pressed
                    val before = abs(a.previousPosition.x - b.previousPosition.x)
                    val now = abs(a.position.x - b.position.x)
                    val center = (a.position.x + b.position.x) / 2
                    zoom.panBy(-(center - (a.previousPosition.x + b.previousPosition.x) / 2) / (size.width - left))
                    // Fingers above each other have no width that could grow.
                    if (before > MIN_SPREAD && now > MIN_SPREAD) zoom.zoomBy(now / before, share(center))
                    event.consume()
                }
            } while (event.changes.any { it.pressed })
        }
    }
}

private const val MIN_SPREAD = 20f

/** What Compose scrolls for one unit, in dp. */
private const val SCROLL_PIXELS = 10f

private fun PointerEvent.consume() = changes.forEach { it.consume() }

/** The same for everybody who has neither a trackpad nor a touch screen, and as the way back to the whole chart. */
@Composable
internal fun ZoomButtons(zoom: ChartZoom, hasKeys: Boolean = false) {
    Row {
        if (zoom.isZoomed) {
            ActionIcon(AppIcon.ZoomReset, "Ganze Kurve zeigen", key = "0".takeIf { hasKeys }, onClick = zoom::reset)
            ActionIcon(AppIcon.ZoomOut, "Verkleinern", key = "−".takeIf { hasKeys }, onClick = zoom::zoomOut)
        }
        ActionIcon(AppIcon.ZoomIn, "Vergrößern", key = "+".takeIf { hasKeys }, onClick = { zoom.zoomIn() })
    }
}
