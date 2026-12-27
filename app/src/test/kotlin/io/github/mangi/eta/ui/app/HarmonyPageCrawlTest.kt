package io.github.mangi.eta.ui.app

import android.content.Intent
import org.junit.Assert.assertEquals
import io.github.mangi.eta.agent.voice.EtaVoiceAssistActivity
import io.github.mangi.eta.agent.voice.VoiceAssistantTileService
import io.github.mangi.eta.data.db.LauncherConversation
import io.github.mangi.eta.ui.LauncherChatShortcuts
import io.github.mangi.eta.ui.MainActivityLaunchRequests
import io.github.mangi.eta.ui.ask.AskActivity
import io.github.mangi.eta.ui.widget.widgetLaunch
import io.github.mangi.eta.ui.widget.widgetVoiceLaunch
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

    @Test fun shortcutsAndSharesKeepTheirTargetsWithoutPhoneControl() {
        val app = RuntimeEnvironment.getApplication()
        val fromLauncher = LauncherChatShortcuts.entries(app, listOf(LauncherConversation("recent", "周报")), 1)
        val recent = MainActivityLaunchRequests.restore(null, fromLauncher.single().intent)
        assertEquals("recent", recent.conversationId)
        assertTrue(MainActivityLaunchRequests.restore(null, widgetLaunch(app)).newChat)
        assertEquals("recent", MainActivityLaunchRequests.restore(null, widgetLaunch(app, "recent")).conversationId)
        for (intent in listOf(widgetVoiceLaunch(app), VoiceAssistantTileService.assistantLaunch(app).intent)) {
            assertEquals(Intent.ACTION_ASSIST, intent.action)
            assertEquals(EtaVoiceAssistActivity::class.java.name, intent.component?.className)
        }
        for (action in listOf(Intent.ACTION_PROCESS_TEXT, Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE)) {
            val share = Intent(action).setType("text/plain").setPackage(app.packageName)
            val activities = app.packageManager.queryIntentActivities(share, 0)
            assertTrue(action, activities.any { it.activityInfo.name == AskActivity::class.java.name })
        }
    }

    @Test fun libraryAndLocalServer() = run("library-and-server",
        AppRoute.ArtifactLibrary(), AppRoute.McpServerHost, AppRoute.McpServerCalls)
}
