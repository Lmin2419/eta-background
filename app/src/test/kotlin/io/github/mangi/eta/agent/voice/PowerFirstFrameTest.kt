package io.github.mangi.eta.agent.voice

import android.app.Activity
import android.app.Application
import android.os.Looper
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = [37], application = Application::class)
class PowerFirstFrameTest {
    @Test fun noWakeBeforeDrawAndOnlyOneAfterTraversal() = withView { view ->
        var count = 0
        view.afterAssistantDraw { count++ }
        view.viewTreeObserver.dispatchOnPreDraw()
        assertEquals(0, count)
        repeat(2) { view.viewTreeObserver.dispatchOnDraw() }
        assertEquals(0, count)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, count)
        view.viewTreeObserver.dispatchOnDraw()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, count)
    }

    @Test fun hiddenBeforeDispatchCannotStartAudio() = withView { view ->
        var count = 0
        view.afterAssistantDraw { count++ }
        view.viewTreeObserver.dispatchOnDraw()
        view.visibility = View.GONE
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, count)
    }

    @Test fun detachedBeforeDispatchCannotStartAudio() = withView { view ->
        var count = 0
        view.afterAssistantDraw { count++ }
        view.viewTreeObserver.dispatchOnDraw()
        (view.parent as android.view.ViewGroup).removeView(view)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, count)
    }

    @Test fun windowBecomesHiddenBeforeDispatchCannotStartAudio() = withView { view ->
        var count = 0
        view.afterAssistantDraw { count++ }
        view.viewTreeObserver.dispatchOnDraw()
        view.windowState = View.GONE
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, count)
    }

    // On SDK 37 Robolectric attaches and draws the test activity with mWindowVisibility
    // still GONE. Drive that WM input explicitly and keep real View attachment/visibility.
    private class TestView(host: Activity) : View(host) {
        var windowState = VISIBLE
        override fun getWindowVisibility() = windowState
    }

    private fun withView(check: (TestView) -> Unit) {
        val host = Robolectric.buildActivity(Activity::class.java).setup().visible()
        try {
            val view = TestView(host.get())
            host.get().setContentView(view)
            shadowOf(Looper.getMainLooper()).idle()
            check(view.isAttachedToWindow && view.isShown && view.windowVisibility == View.VISIBLE)
            check(view)
        } finally {
            host.pause().stop().destroy()
        }
    }
}
