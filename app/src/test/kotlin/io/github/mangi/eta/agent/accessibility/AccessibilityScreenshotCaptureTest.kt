package io.github.mangi.eta.agent.accessibility

import android.app.Application
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AccessibilityScreenshotCaptureTest {
    @Test fun unresolvedApplicationWindowBlocksCaptureWhenAnEntryPackageIsExcluded() {
        val result = capture(null)
        assertEquals(AgentAccessibilityService.ScreenshotCaptureResult.blockedByUnknownWindow(1, listOf(42)), result)
    }

    @Test fun excludedEntryWindowIsNeverSubmittedEvenWhenItIsActive() {
        val result = capture("entry.app")
        assertEquals(AgentAccessibilityService.ScreenshotCaptureResult.unavailable(), result)
    }

    private fun capture(pkg: String?): AgentAccessibilityService.ScreenshotCaptureResult {
        val controller = Robolectric.buildService(AgentAccessibilityService::class.java).create()
        val worker = Executors.newSingleThreadExecutor()
        try {
            val service = controller.get()
            val window = AccessibilityWindowInfo.obtain()
            shadowOf(window).apply {
                setId(42)
                setType(AccessibilityWindowInfo.TYPE_APPLICATION)
                setBoundsInScreen(Rect(0, 0, 100, 100))
                setActive(true)
                if (pkg != null) setRoot(AccessibilityNodeInfo.obtain().apply { packageName = pkg })
            }
            shadowOf(service).setWindows(listOf(window))
            val submissions = AtomicInteger()
            val capture = worker.submit<AgentAccessibilityService.ScreenshotCaptureResult> {
                service.screenshots.captureExcludingOverlays(setOf("entry.app")) { submissions.incrementAndGet() }
            }.get(2, TimeUnit.SECONDS)
            assertEquals(1, submissions.get())
            return capture
        } finally {
            worker.shutdownNow()
            controller.destroy()
        }
    }
}
