package io.github.mangi.eta.ui.components

import io.github.mangi.eta.ui.screens.settings.PhoneRunIndicators
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.config.TaskProgressSurface
import io.github.mangi.eta.ui.app.HarmonySettings
import io.github.mangi.eta.ui.missingCount
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.ui.model.PermissionHealthAction
import io.github.mangi.eta.ui.model.PermissionHealthItemUi
import io.github.mangi.eta.ui.model.PermissionHealthUiState
import io.github.mangi.eta.ui.model.PermissionStatusUi
import io.github.mangi.eta.ui.screens.permissions.PermissionHealthScreen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "b+zh+Hans-w540dp-h1100dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HarmonyPermissionsTest {
    private lateinit var activity: ComponentActivity
    private var panel: Stage3TestPanel? = null
    private val actions = mutableListOf<PermissionHealthAction>()
    private val permissions = mapOf(
        "accessibility" to "无障碍服务", "root" to "Root 权限", "overlay" to "悬浮窗权限",
        "notifications" to "通知权限", "microphone" to "麦克风权限",
    )
    private val state = PermissionHealthUiState(permissions.map { (id, name) ->
        PermissionHealthItemUi(id, name, "", PermissionStatusUi.Missing, "设置$name")
    })

    @Before fun setUp() {
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().get()
        HarmonyContainer.forTest = true
        HarmonyContainer.detected = null
        Prefs.initLocal(activity)
    }

    @After fun tearDown() {
        panel?.close()
        HarmonyContainer.detected = null
        HarmonyContainer.forTest = null
        Prefs.setPhoneSystem("")
        flushMainLooperAfterTest()
    }

    private fun page() = Stage3TestPanel(activity) { PermissionHealthScreen(state, { actions += it }) }
        .also { panel = it; it.advance(30) }

    private fun shown(text: String) = panel!!.nodes().any { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.contains(text) }
    }

    private fun click(text: String) {
        val page = panel!!
        page.click(page.nodes().first { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } })
        page.advance(40)
    }

    private fun assertContainerPermissions() {
        assertTrue(shown(activity.getString(R.string.phone_system_harmony_note)))
        val projected = HarmonySettings.permissions(state, true)
        assertEquals(3, projected.missingCount())
        assertEquals(4, HarmonySettings.permissions(state, false).missingCount())
        for (id in projected.items.map { it.id }) assertTrue(id, shown(activity.getString(HarmonySettings.path(id))))
        assertTrue(shown(activity.getString(R.string.permission_group_missing, 3)))
        for (name in listOf("悬浮窗权限", "通知权限", "麦克风权限")) assertTrue(name, shown(name))
        for (text in listOf("无障碍服务", "Root 权限", "调试通道", "无线调试", "电脑转接", "开发者选项",
            activity.getString(R.string.one_tap_title), activity.getString(R.string.eta_ready_engine))) {
            assertFalse(text, shown(text))
        }
    }

    @Test fun theContainerOpensEachAvailablePermissionWithoutAnySetupCard() {
        val page = page()
        assertContainerPermissions()
        for (id in listOf("overlay", "notifications", "microphone")) {
            click("设置" + permissions.getValue(id))
            assertEquals(id, (actions.last() as PermissionHealthAction.OpenItemAction).itemId)
        }
        assertEquals(3, actions.size)
        page.capture("harmony-permissions")
    }

    @Test fun containerPresentsTheOldSystemChoiceAsAnOrdinaryNotification() {
        val original = Prefs.taskProgressSurface()
        try {
            assertTrue(Prefs.setTaskProgressSurface(TaskProgressSurface.SYSTEM))
            val page = Stage3TestPanel(activity) { PhoneRunIndicators(AppearanceSettings()) {} }
            panel = page
            page.advance(30)
            assertTrue(shown(activity.getString(R.string.run_indicators_desktop_notification_summary)))
            assertFalse(shown(activity.getString(R.string.run_indicators_glow)))
            assertFalse(shown("实况"))
            assertEquals(TaskProgressSurface.SYSTEM, Prefs.taskProgressSurface())
        } finally {
            Prefs.setTaskProgressSurface(original)
        }
    }

    @Test fun choosingThePhoneSystemSwitchesThePage() {
        HarmonyContainer.forTest = null
        val page = page()
        assertTrue(shown(activity.getString(R.string.one_tap_title)))
        page.capture("phone-system-android")
        click(activity.getString(R.string.phone_system_harmony))
        assertTrue(HarmonyContainer.active(activity))
        assertContainerPermissions()
        page.capture("phone-system-harmony")
        click(activity.getString(R.string.phone_system_android))
        assertTrue(shown(activity.getString(R.string.one_tap_title)))
        assertFalse(HarmonyContainer.active(activity))
        assertTrue(actions.isEmpty())
    }

    @Test fun detectedContainerNeedsConfirmationBeforeChangingToAndroid() {
        HarmonyContainer.forTest = null
        org.robolectric.shadows.ShadowBuild.setManufacturer("HUAWEI")
        val page = page()
        assertContainerPermissions()
        val android = activity.getString(R.string.phone_system_android)
        click(android)
        assertTrue(shown(activity.getString(R.string.task_island_confirm)))
        assertTrue(HarmonyContainer.active(activity))
        assertEquals("", Prefs.phoneSystem())
        click(activity.getString(R.string.action_cancel))
        assertTrue(HarmonyContainer.active(activity))
        click(android)
        page.click(page.nodes().last { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == android } })
        page.advance(40)
        assertFalse(HarmonyContainer.active(activity))
        assertEquals("android", Prefs.phoneSystem())
    }
}
