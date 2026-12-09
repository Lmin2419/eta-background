package io.github.mangi.eta.ui.app

import android.app.Application
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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
        assertEquals(listOf(Onboarding.MODELS, Onboarding.ACCESSIBILITY, Onboarding.OVERLAY, Onboarding.ENGINE, Onboarding.TRY), none.map { it.key })
        assertTrue(none.none { it.done })
        val some = Onboarding.steps(modelReady = true, permissions = permissions("accessibility", "root"), engineReady = false)
        assertEquals(listOf(true, true, false, false, false), some.map { it.done })
        val all = Onboarding.steps(modelReady = true, permissions = permissions("accessibility", "overlay", "root"), engineReady = true)
        assertEquals(listOf(true, true, true, true, false), all.map { it.done })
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
            listOf("Getting Started", "Choose a Model", "Turn on Accessibility").forEach { e ->
                assertTrue("onboarding-$suffix 缺少「$e」：$seen", seen.any { e in it })
            }
        }
    }
}
