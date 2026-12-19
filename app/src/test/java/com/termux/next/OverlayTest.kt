package com.termux.next

import android.app.Application
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ComposeView
import com.termux.app.TermuxActivity
import com.termux.next.ui.TermuxNextChatOverlay
import com.termux.next.ui.TermuxNextRawTopBar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], qualifiers = "w320dp-h640dp-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class OverlayTest {
    @Test fun chatAndRawTakeTurnsOwningTheDisplay() {
        // Attach a Termux context without bootstrapping a shell or starting a service.
        val termux = Robolectric.buildActivity(TermuxActivity::class.java).get()
        val controller = TermuxNextController(termux)
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = host.get()
            val chat = ComposeView(activity).apply { setContent { TermuxNextChatOverlay(controller) } }
            val raw = ComposeView(activity).apply { setContent { TermuxNextRawTopBar(controller) {} } }
            activity.setContentView(FrameLayout(activity).apply {
                addView(chat)
                addView(raw)
            })
            fun height(view: View): Int {
                shadowOf(Looper.getMainLooper()).idleFor(80, TimeUnit.MILLISECONDS)
                view.measure(
                    View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.AT_MOST)
                )
                view.layout(0, 0, 320, view.measuredHeight)
                return view.measuredHeight
            }
            assertEquals(640, height(chat))
            assertEquals(0, height(raw))
            controller.setPreferredMode(TermuxUiMode.RAW_TERMINAL)
            assertEquals(0, height(chat))
            assertTrue(height(raw) in 40..64)
            controller.setPreferredMode(TermuxUiMode.CHAT)
            assertEquals(640, height(chat))
        } finally {
            controller.onDestroy()
            host.pause().stop().destroy()
        }
    }
}
