package dev.nguekwang.vnitas.ui.common

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.unit.IntSize

/** How far a photo or a video is zoomed in (1x to 5x) and where it was dragged to. */
class Zoom {
    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set
    val zoomed get() = scale > 1f

    fun reset() {
        scale = 1f
        offset = Offset.Zero
    }

    /** A double tap at [tap]: in to 2.5x around it, or back out. */
    fun toggle(tap: Offset, size: IntSize) {
        if (zoomed) return reset()
        scale = 2.5f
        offset = (Offset(size.width / 2f, size.height / 2f) - tap) * 1.5f
    }

    /** A pinch by [zoom] and a drag by [pan]; the picture stays over the screen. */
    fun move(zoom: Float, pan: Offset, size: IntSize) {
        scale = (scale * zoom).coerceIn(1f, 5f)
        val maxX = size.width * (scale - 1) / 2f
        val maxY = size.height * (scale - 1) / 2f
        val o = offset + pan
        offset = Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
    }
}

/**
 * The one set of zoom gestures, for a photo and for a video: pinch to zoom, drag to move while
 * zoomed, double tap to zoom in and back out. It looks before what is under it does, so it
 * works over a player too, whose own touches (a tap, its buttons) still reach it; a touch that
 * starts where [own] says (the time bar) is left alone. [onTap] hears a single tap, for what
 * has no tap of its own (a photo). [onZoomChanged] hears whether it is zoomed after each gesture.
 */
fun Modifier.zoomGestures(
    key: Any?,
    zoom: Zoom,
    own: (Offset) -> Boolean = { false },
    onTap: (() -> Unit)? = null,
    onZoomChanged: (Boolean) -> Unit,
): Modifier = pointerInput(key) {
    /** Follows the finger that went [down] until all are up; true when it was a tap. */
    suspend fun AwaitPointerEventScope.follow(down: PointerInputChange): Boolean {
        var tap = true
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.size > 1) tap = false
            event.changes.firstOrNull { it.id == down.id }?.let { if ((it.position - down.position).getDistance() > viewConfiguration.touchSlop) tap = false }
            if (event.changes.size > 1 || zoom.zoomed) {
                zoom.move(event.calculateZoom(), event.calculatePan(), size)
                event.changes.forEach { if (it.positionChanged()) it.consume() }
            }
        } while (event.changes.any { it.pressed })
        if (!tap) onZoomChanged(zoom.zoomed)
        return tap
    }
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (own(down.position) || !follow(down)) return@awaitEachGesture
        val second = withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) { awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial) }
        if (second == null) {
            onTap?.invoke()
        } else if (follow(second)) {
            zoom.toggle(second.position, size)
            onZoomChanged(zoom.zoomed)
        }
    }
}
