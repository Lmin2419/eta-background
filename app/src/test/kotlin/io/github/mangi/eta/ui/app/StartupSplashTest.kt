package io.github.mangi.eta.ui.app

import android.app.Application
import android.view.View
import androidx.activity.ComponentActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class StartupSplashTest {
    @Test
    fun `仅在首帧必要配置未就绪时阻止绘制`() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).create()
        try {
            val activity = controller.get()
            var ready = false
            var checks = 0
            var frames = 0
            activity.installStartupSplash(onFirstFrame = { frames++ }) {
                checks++
                ready
            }
            val observer = activity.findViewById<View>(android.R.id.content).viewTreeObserver

            assertTrue(observer.dispatchOnPreDraw())
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            assertEquals(0, frames)
            ready = true
            assertFalse(observer.dispatchOnPreDraw())
            // 31.2 启动计时：放行的那一帧画完后记一次「第一帧」，之后不再记。
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            assertEquals(1, frames)

            ready = false
            assertFalse(observer.dispatchOnPreDraw())
            assertEquals(2, checks)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            assertEquals(1, frames)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `准备期间销毁页面会移除绘制拦截`() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).create()
        val activity = controller.get()
        var checks = 0
        activity.installStartupSplash {
            checks++
            false
        }
        val observer = activity.findViewById<View>(android.R.id.content).viewTreeObserver
        assertTrue(observer.dispatchOnPreDraw())

        controller.destroy()

        assertFalse(observer.dispatchOnPreDraw())
        assertEquals(1, checks)
    }
}
