package io.github.mangi.eta.agent.browser

import android.app.Application
import android.graphics.Paint
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.media.ImageReader
import android.webkit.WebView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class BrowserSurfaceRollbackTest {
    @Test fun rejectedChildNeverRetainsADisplayOrStage() {
        val app = RuntimeEnvironment.getApplication()
        val manager = checkNotNull(app.getSystemService(DisplayManager::class.java))
        val host = BrowserLiveSurfaceHost()
        val baseline = manager.displays.map { it.displayId }.toSet()
        val view = object : WebView(app) {
            var reject = false
            override fun setLayerType(layerType: Int, paint: Paint?) {
                if (reject) throw IllegalStateException("reparent failed")
                super.setLayerType(layerType, paint)
            }
        }
        ImageReader.newInstance(320, 480, PixelFormat.RGBA_8888, 2).use { reader ->
            try {
                assertTrue(reader.surface.isValid)
                view.reject = true
                repeat(30) {
                    assertFalse(host.attachSurfaceOnMain(app, reader.surface, 320, 480, 200, view))
                    assertFalse(host.isActive)
                    assertNull(host.presentationContext)
                    assertEquals(baseline, manager.displays.map { it.displayId }.toSet())
                }
            } finally {
                view.reject = false
                host.detachOnMain(view)
                host.detachOnMain(null)
                view.destroy()
            }
        }
    }
}
