package io.github.cmdjulian.tippkurve.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChartZoomTest {
    private val zoom = ChartZoom()

    @Test
    fun keepsWhatIsUnderTheFingers() {
        zoom.zoomBy(4f, focus = 0.75f)
        assertEquals(0.75f, zoom.toChart(0.75f), 0.001f)
        zoom.zoomBy(2f, focus = 0.25f)
        assertEquals(zoom.toChart(0.25f), 0.625f, 0.001f)
        assertEquals(0.25f, zoom.toView(0.625f), 0.001f)
    }

    @Test
    fun neverLeavesTheChart() {
        zoom.panBy(3f)
        assertEquals(0f, zoom.start)
        zoom.zoomBy(2f, focus = 0f)
        zoom.panBy(3f)
        assertEquals(1f, zoom.end, 0.001f)
        zoom.zoomBy(0.1f, focus = 0f)
        assertFalse(zoom.isZoomed)
        assertEquals(0f, zoom.start)
    }

    @Test
    fun followsAPositionOnlyIfItIsOutOfSight() {
        zoom.zoomBy(4f, focus = 0f)
        zoom.reveal(0.1f)
        assertEquals(0f, zoom.start)
        zoom.reveal(0.6f)
        assertTrue(0.6f in zoom.start..zoom.end)
        zoom.reveal(1f)
        assertEquals(1f, zoom.end, 0.001f)
    }
}
