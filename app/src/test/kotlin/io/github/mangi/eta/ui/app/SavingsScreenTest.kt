package io.github.mangi.eta.ui.app

import android.app.Application
import android.view.PixelCopy
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.agent.runtime.SavingsMode
import io.github.mangi.eta.ui.model.AgentModelOptionUi
import io.github.mangi.eta.ui.model.AgentModelPickerUiState
import io.github.mangi.eta.ui.model.AgentModelProviderGroupUi
import io.github.mangi.eta.ui.screens.usage.SavingsPreferences
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SavingsScreenTest {
    @Test fun userCanOptInChooseAnEnabledModelAndReopenEveryLayout() {
        DeviceModeScreens.initEnvironment()
        val context = RuntimeEnvironment.getApplication()
        val normal = AgentModelOptionUi("normal", "p", "示例服务商", "", "normal", "默认模型", null)
        val economy = normal.copy(id = "economy", modelId = "economy", displayName = "轻量模型")
        val models = AgentModelPickerUiState(listOf(AgentModelProviderGroupUi("p", "示例服务商", "", listOf(normal, economy))), normal)
        for ((variant, dark, scale) in listOf(Triple("light", false, 1f), Triple("dark", true, 1f), Triple("font200", false, 2f))) {
            val shot = DeviceModeScreens.capture("savings-" + variant, dark = dark, fontScale = scale, deviceMode = false, act = { panel ->
                fun node(label: String) = panel.nodes().first { it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { t -> label in t.text } }
                panel.advance(20)
                if (variant == "light") {
                    assertFalse(SavingsMode.enabled(context))
                    panel.click(node("省钱模式"))
                    panel.advance(12)
                    panel.click(node("简单消息使用的模型"))
                    panel.advance(18)
                    panel.click(node("示例服务商 · 轻量模型"))
                    panel.advance(18)
                }
                assertEquals("economy", SavingsMode.modelId(context))
                node("省钱模型单价")
                node("近 7 天")
            }) {
                DeviceModeScreens.SettingsProviders { SavingsPreferences(models, 3, 2, .013) }
            }
            assertEquals(PixelCopy.SUCCESS, shot.result)
        }
    }
}
