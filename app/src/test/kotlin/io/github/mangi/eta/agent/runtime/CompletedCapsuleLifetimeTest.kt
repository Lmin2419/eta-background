package io.github.mangi.eta.agent.runtime

import android.app.Application
import android.os.Looper
import android.view.WindowManager
import androidx.compose.ui.platform.ComposeView
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.ui.theme.EtaMotion
import java.lang.reflect.Proxy
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class CompletedCapsuleLifetimeTest {
    private fun checkLifetime(replace: Boolean) {
        SettingsDataStore.init(RuntimeEnvironment.getApplication())
        val controller = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = controller.get()
            val type = service.javaClass
            fun field(name: String) = type.getDeclaredField(name).apply { isAccessible = true }
            fun put(name: String, value: Any) = field(name).set(service, value)
            val request = AgentRuntimeWire.RunRequest(
                runId = "completed", prompt = "说明",
                config = AgentModelClient.ModelConfig(baseUrl = "https://example.invalid",
                    apiKey = "", model = "fixture", systemPrompt = ""), images = emptyList(), history = emptyList(),
            )
            val run = RuntimeRunRegistry.Run(request, AgentRuntimeSession(request.runId))
            val view = ComposeView(service).apply { keepScreenOn = true }
            val wm = Proxy.newProxyInstance(type.classLoader, arrayOf(WindowManager::class.java)) { _, _, _ -> null }
            val params = WindowManager.LayoutParams()
            put("windowManager", wm)
            put("capsuleView", view)
            put("displayedRun", run)
            put("capsuleParams", params)
            val hold = type.getDeclaredMethod("holdCompletedCapsule").apply { isAccessible = true }
            put("taskCompletionAlertsEnabled", true)
            assertEquals(false, hold.invoke(service))
            run.session.complete(AgentRuntimeWire.RunResult(request.runId, true, "done"))
            put("taskCompletionAlertsEnabled", false)
            assertEquals(false, hold.invoke(service))
            put("taskCompletionAlertsEnabled", true)
            assertEquals(true, hold.invoke(service))
            assertFalse(view.keepScreenOn)
            assertTrue(params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
            val clock = shadowOf(Looper.getMainLooper())
            val motion = EtaMotion()
            clock.idleFor(Duration.ofMillis(motion.islandHoldMillis - 1))
            assertSame(view, field("capsuleView").get(service))
            val next = if (replace) ComposeView(service) else null
            if (next != null) put("capsuleView", next)
            clock.idleFor(Duration.ofMillis(motion.toastExit + 2L))
            assertSame(next, field("capsuleView").get(service))
        } finally {
            controller.destroy()
        }
    }

    @Test fun finishesWithoutConsumingTouches() = checkLifetime(false)
    @Test fun timerNeverRemovesAReplacement() = checkLifetime(true)
}
