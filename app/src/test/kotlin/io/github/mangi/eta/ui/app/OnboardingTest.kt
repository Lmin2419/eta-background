package io.github.mangi.eta.ui.app

import android.app.Application
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.Model
import io.github.mangi.eta.data.model.OpenAiCompatibleProviderSetting
import io.github.mangi.eta.ui.app.hub.Onboarding
import io.github.mangi.eta.ui.app.hub.OnboardingScreen
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.model.PermissionHealthItemUi
import io.github.mangi.eta.ui.model.PermissionHealthUiState
import io.github.mangi.eta.ui.model.PermissionStatusUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 17.1 上手引导：什么时候自动弹、每一步怎么算完成，以及页面截图（浅色、深色、200% 字体）。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OnboardingTest {
    @Before fun setUp() = DeviceModeScreens.initEnvironment()

    private val model = Model("m1", "m1", "Model One")
    private fun provider(key: String, enabled: Boolean = true, models: List<Model> = listOf(model)) =
        OpenAiCompatibleProviderSetting(id = "p-$key", name = "P", baseUrl = "https://example.invalid", apiKey = key,
            isEnabled = enabled, models = models)

    private fun permissions(vararg ready: String) = PermissionHealthUiState(
        listOf("accessibility", "overlay", "root").map { id ->
            PermissionHealthItemUi(id, id, "", if (id in ready) PermissionStatusUi.Available else PermissionStatusUi.Missing, null)
        },
    )

    @Test fun modelReadyNeedsAnEnabledProviderWithKeyOrAccount() {
        assertFalse(Onboarding.modelReady(emptyList()) { false })
        assertFalse(Onboarding.modelReady(listOf(provider(""))) { false })
        assertTrue(Onboarding.modelReady(listOf(provider(""))) { true })
        assertTrue(Onboarding.modelReady(listOf(provider("sk-test"))) { false })
        assertFalse(Onboarding.modelReady(listOf(provider("sk-test", enabled = false))) { false })
        assertFalse(Onboarding.modelReady(listOf(provider("sk-test", models = emptyList()))) { false })
    }

    @Test fun autoShowsOnlyOnFirstOpenWithoutAModel() {
        assertTrue(Onboarding.shouldAutoShow(seen = false, modelReady = false))
        assertFalse(Onboarding.shouldAutoShow(seen = false, modelReady = true))
        assertFalse(Onboarding.shouldAutoShow(seen = true, modelReady = false))
    }

    @Test fun stepsFollowPermissionsAndEngine() {
        val none = Onboarding.steps(modelReady = false, permissions = permissions(), engineReady = null)
        assertEquals(listOf(Onboarding.MODELS, Onboarding.PERMISSIONS, Onboarding.ENGINE, Onboarding.TRY), none.map { it.key })
        assertEquals(R.string.onboarding_step_permissions_summary, none[1].summary)
        assertTrue(none.none { it.done })
        val some = Onboarding.steps(modelReady = true, permissions = permissions("accessibility", "root"), engineReady = false)
        // 无障碍和悬浮窗都开了，「开权限」才算完成。
        assertEquals(listOf(true, false, false, false), some.map { it.done })
        val all = Onboarding.steps(modelReady = true, permissions = permissions("accessibility", "overlay", "root"), engineReady = true)
        assertEquals(listOf(true, true, true, false), all.map { it.done })
    }

    @Test
    @Config(sdk = [30])
    fun android11ExplainsManualSetupWithoutChangingTheHarmonySteps() {
        val steps = Onboarding.steps(modelReady = true, permissions = permissions(), engineReady = false)
        assertEquals(R.string.device_onboarding_permissions_legacy, steps[1].summary)
        val manual = Onboarding.steps(true, permissions("accessibility", "overlay"), false)
        assertTrue(manual[1].done)
        assertFalse(manual[2].done)
        val harmony = Onboarding.steps(true, permissions("overlay"), false, harmony = true)
        assertEquals(R.string.onboarding_step_permissions_harmony_summary, harmony[1].summary)
        assertTrue(harmony[1].done)
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val shot = DeviceModeScreens.capture("onboarding-manual-30", deviceMode = false, act = { panel ->
            assertTrue(context.getString(R.string.device_onboarding_permissions_legacy) in panel.texts())
        }) {
            DeviceModeScreens.SettingsProviders { OnboardingScreen(steps, onStep = {}, onFinish = {}, onBack = {}) }
        }
        assertEquals(android.view.PixelCopy.SUCCESS, shot.result)
    }

    @Test fun harmonyPhonesGetTheirOwnSteps() {
        fun steps(vararg ready: String) = Onboarding.steps(modelReady = true, permissions = permissions(*ready), engineReady = null, harmony = true)
        assertEquals(listOf(Onboarding.MODELS, Onboarding.PERMISSIONS, Onboarding.TRY), steps().map { it.key })
        // 卓易通里没有安卓的无障碍，开了悬浮窗就算数。
        assertEquals(listOf(true, true, false), steps("overlay").map { it.done })
        assertEquals(listOf(true, false, false), steps("root", "accessibility").map { it.done })
        assertEquals(R.string.eta_ready_overlay, steps()[1].title)
        assertEquals(R.string.onboarding_step_try_harmony_title, steps().last().title)
        var seen = emptyList<String>()
        val shot = DeviceModeScreens.capture("onboarding-harmony", dark = false, fontScale = 1f, deviceMode = false,
            act = { seen = it.texts() }) {
            DeviceModeScreens.SettingsProviders { OnboardingScreen(steps(), onStep = {}, onFinish = {}, onBack = {},
                system = io.github.mangi.eta.ui.components.PhoneSystemChoice(true) {}) }
        }
        assertEquals(android.view.PixelCopy.SUCCESS, shot.result)
        assertTrue(seen.toString(), seen.any { it.startsWith("Three steps") })
        assertTrue(seen.toString(), seen.any { it == "Overlay" })
        assertFalse(seen.any { it.contains("Four steps") || it.contains("system settings", ignoreCase = true) })
    }

    @Test fun sampleTaskOnlyUsesPhoneSettingsOnAndroid() {
        for (root in listOf(false, true)) {
            assertEquals(R.string.onboarding_sample_task_harmony, Onboarding.sampleTask(harmony = true, rootAvailable = root))
        }
        assertEquals(R.string.onboarding_sample_task, Onboarding.sampleTask(harmony = false, rootAvailable = false))
        assertEquals(R.string.onboarding_sample_task_background, Onboarding.sampleTask(harmony = false, rootAvailable = true))
    }

    private fun Stage3TestPanel.texts(): List<String> = nodes().flatMap { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    }

    @Test fun screenshots() {
        val steps = Onboarding.steps(modelReady = true, permissions = permissions("accessibility"), engineReady = false)
        listOf(Triple("light", false, 1f), Triple("dark", true, 1f), Triple("font200", false, 2f)).forEach { (suffix, dark, scale) ->
            var seen = emptyList<String>()
            val shot = DeviceModeScreens.capture("onboarding-$suffix", dark = dark, fontScale = scale, deviceMode = false,
                act = { seen = it.texts() }) {
                DeviceModeScreens.SettingsProviders { OnboardingScreen(steps, onStep = {}, onFinish = {}, onBack = {}) }
            }
            assertEquals(android.view.PixelCopy.SUCCESS, shot.result)
            assertTrue("onboarding-$suffix must not be blank", shot.ink > 300)
            listOf("Getting Started", "Choose a Model", "Turn on permissions").forEach { e ->
                assertTrue("onboarding-$suffix 缺少「$e」：$seen", seen.any { e in it })
            }
        }
    }
}
