package io.github.mangi.eta.ui.app

import android.app.Application
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.agent.runtime.AgentExecutionService
import io.github.mangi.eta.agent.tool.AgentToolCapabilities
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.ui.navigation.AppRoute
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 和安卓巡检走同一套路由、详情数据、侧栏和会话。额外覆盖成品库和本机 MCP 服务。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HarmonyPageCrawlTest : PageCrawlTest() {
    override val container = true

    @Before fun disableAndroidCapabilities() {
        HarmonyContainer.forTest = true
        val app = RuntimeEnvironment.getApplication()
        Prefs.setBuiltinAdbPaired(false)
        val caps = AgentToolCapabilities.capture(app)
        assertTrue(caps.harmonyContainer)
        assertFalse(caps.accessibilityAvailable)
        assertFalse(caps.accessibilityRecoveryAvailable)
        assertFalse(caps.rootAvailable)
        assertFalse(caps.shellSwitches)
        assertFalse(Prefs.builtinAdbPaired())
        assertFalse(AgentExecutionService.liveUpdatesAvailable(app))
    }

    @After fun clearOverride() {
        HarmonyContainer.forTest = null
    }

    @Test fun libraryAndLocalServer() = run("library-and-server",
        AppRoute.ArtifactLibrary(), AppRoute.McpServerHost, AppRoute.McpServerCalls)
}
