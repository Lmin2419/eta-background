package io.github.mangi.eta.agent.browser

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class BrowserInputDeadlineTest {
    @Test fun inputNeverBlocksItsOwnLooper() {
        val view = WebView(RuntimeEnvironment.getApplication())
        val handler = Handler(Looper.getMainLooper())
        try {
            assertSame(Thread.currentThread(), handler.looper.thread)
            val before = System.nanoTime()
            assertFalse(BrowserNativeInputDriver.pressKey(handler, view, "Enter"))
            // A self-post used to wait the full 1500 ms.
            assertTrue(System.nanoTime() - before < 1_000_000_000L)
        } finally {
            view.destroy()
        }
    }
}
