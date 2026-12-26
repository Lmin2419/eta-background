package io.github.mangi.eta.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.agent.device.harmony.FakeHdcd
import io.github.mangi.eta.agent.device.harmony.HarmonyLink
import io.github.mangi.eta.agent.device.harmony.HdcEndpoint
import io.github.mangi.eta.agent.device.harmony.HdcKey
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.ui.screens.permissions.PermissionHealthScreen
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 卓易通里的权限页：安卓那张「一键全部开启」换成鸿蒙调试通道，连上后逐项列出能用什么。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "b+zh+Hans-w540dp-h1100dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HarmonyLinkCardTest {
    private lateinit var activity: ComponentActivity
    private var phone: FakeHdcd? = null
    private var panel: Stage3TestPanel? = null

    @Before fun setUp() {
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().get()
        HarmonyContainer.forTest = true
        Prefs.initLocal(activity)
        HarmonyLink.resetForTest()
        HarmonyLink.keyForTest = HdcKey.generate()
        HarmonyLink.findPort = { phone?.let { HdcEndpoint("127.0.0.1", it.port) } }
    }

    @After fun tearDown() {
        panel?.close()
        phone?.close()
        HarmonyLink.resetForTest()
        HarmonyContainer.forTest = null
        flushMainLooperAfterTest()
    }

    private fun shown(id: Int) = panel!!.nodes().any { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.startsWith(activity.getString(id)) }
    }

    private fun waitFor(what: String, ready: () -> Boolean) {
        val deadline = System.nanoTime() + 15_000_000_000L
        while (!ready()) { check(System.nanoTime() < deadline) { "$what: ${HarmonyLink.state.value}" }; Thread.sleep(20); panel!!.advance(2) }
    }

    @Test fun theCardLeadsFromStepsToAWorkingLink() {
        panel = Stage3TestPanel(activity) { PermissionHealthScreen(io.github.mangi.eta.ui.preview.FakeAgentUiStates.permissionHealth, {}) }
        val page = panel!!
        page.advance(30)
        assertTrue(shown(R.string.harmony_link_title))
        assertFalse("安卓的一键开启在这里没用，不该出现", shown(R.string.one_tap_title))
        assertTrue(shown(R.string.harmony_link_steps))
        page.capture("harmony-link-off")

        HarmonyLink.connect(activity)
        waitFor("no port") { shown(R.string.harmony_link_problem_port) }
        page.capture("harmony-link-port")

        phone = FakeHdcd(execute = { command -> when {
            "dumpLayout" in command -> """{"attributes":{"type":"root","bounds":"[0,0][1216,2688]"},"children":[{"attributes":{"type":"Text","bounds":"[0,0][90,90]","text":"a"}}]}"""
            "snapshot_display" in command -> "error: snapshot display is not allowed"
            "bm dump" in command -> "ID: 100:\n\tcom.example.notes"
            else -> "Phone 6.0.0"
        }.toByteArray() to 0 })
        HarmonyLink.connect(activity)
        waitFor("connected") { shown(R.string.harmony_link_action_forget) && shown(R.string.harmony_check_layout) }
        assertFalse("连上以后不再教怎么开", shown(R.string.harmony_link_steps))
        assertTrue("没看成时要显示手机说的原因", page.nodes().any { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { "not allowed" in it.text }
        })
        assertFalse("后台引擎在这里用不了", shown(R.string.permission_group_engine))
        page.capture("harmony-link-ready")
    }
}
