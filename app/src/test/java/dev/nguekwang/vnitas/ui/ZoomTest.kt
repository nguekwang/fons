package dev.nguekwang.vnitas.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import dev.nguekwang.vnitas.ui.common.Zoom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The one zoom of photos and videos: 1x to 5x, and the picture never leaves the screen. */
class ZoomTest {
    private val size = IntSize(1000, 2000)

    @Test fun pinchStaysBetweenOneAndFive() {
        val zoom = Zoom()
        zoom.move(0.5f, Offset.Zero, size)
        assertEquals(1f, zoom.scale)
        assertFalse(zoom.zoomed)
        zoom.move(9f, Offset.Zero, size)
        assertEquals(5f, zoom.scale)
        assertTrue(zoom.zoomed)
    }

    @Test fun dragStopsAtTheEdgeOfThePicture() {
        val zoom = Zoom()
        zoom.move(2f, Offset(9999f, -9999f), size)
        assertEquals(Offset(500f, -1000f), zoom.offset)
        zoom.move(1f, Offset(100f, 0f), size)
        assertEquals(Offset(500f, -1000f), zoom.offset)
    }

    @Test fun doubleTapGoesInAroundTheTapAndBackOut() {
        val zoom = Zoom()
        zoom.toggle(Offset(500f, 1000f), size)
        assertEquals(2.5f, zoom.scale)
        assertEquals(Offset.Zero, zoom.offset)
        zoom.toggle(Offset(0f, 0f), size)
        assertEquals(1f, zoom.scale)
        assertEquals(Offset.Zero, zoom.offset)
    }
}
