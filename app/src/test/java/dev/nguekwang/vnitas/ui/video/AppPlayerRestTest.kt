package dev.nguekwang.vnitas.ui.video

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import dev.nguekwang.vnitas.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Nothing lies over the picture for long (owner, 2027-01-02: in landscape the time bar lay over
 * it): a moment after the last tap the time bar and the controls go, playing or paused, and a
 * tap brings them back.
 */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w860dp-h400dp-xhdpi", application = dev.nguekwang.vnitas.App::class)
class AppPlayerRestTest {
    private fun pass(ms: Long) = repeat((ms / 100).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)) }

    private fun tap(view: View) {
        val at = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            MotionEvent.obtain(at, at, action, view.width * 0.75f, view.height * 0.25f, 0).let { view.dispatchTouchEvent(it); it.recycle() }
        }
    }

    @Test fun theTimeBarAndTheControlsGoAfterTheLastTap() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val player = AppPlayer.build(activity)
        player.setMediaItems(listOf(MediaItem.fromUri("file:///none/a.mp4")))
        val view: PlayerView = AppPlayer.view(activity, player, onControls = {})
        activity.setContentView(FrameLayout(activity).apply { addView(view, ViewGroup.LayoutParams(-1, -1)) })
        val thin = view.findViewById<View>(R.id.player_thin_bar)
        val controls = view.findViewById<View>(androidx.media3.ui.R.id.exo_controller)
        fun shown() = (thin.visibility == View.VISIBLE) to (controls.visibility == View.VISIBLE)

        // Paused, just opened: the controls are there, then go, and it stays paused.
        view.showController()
        pass(500)
        assertEquals("paused, just opened", false to true, shown())
        pass(4000)
        assertEquals("paused, left alone", false to false, shown())
        assertEquals(false, player.playWhenReady)

        // A tap plays and brings the time bar back (the thin one, or the controls with theirs); left alone it goes again.
        tap(view)
        pass(500)
        assertEquals(true, player.playWhenReady)
        assertEquals("after a tap", true, shown().let { it.first || it.second })
        pass(4000)
        assertEquals("playing, left alone", false to false, shown())
        player.release()
    }
}
