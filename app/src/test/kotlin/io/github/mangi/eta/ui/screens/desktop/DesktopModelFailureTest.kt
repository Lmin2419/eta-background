package io.github.mangi.eta.ui.screens.desktop

import android.app.Application
import android.content.ClipboardManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.remote.DesktopBridgeException
import io.github.mangi.eta.agent.remote.DesktopBridgeProtocol
import io.github.mangi.eta.agent.remote.DesktopItem
import io.github.mangi.eta.agent.remote.DesktopSessionState
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.ChatMessageItem
import io.github.mangi.eta.ui.components.EtaAppOverlayHost
import io.github.mangi.eta.ui.components.LocalRemoteComposer
import io.github.mangi.eta.ui.components.RemoteComposer
import io.github.mangi.eta.ui.components.Stage3TestPanel
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "zh-rCN-w411dp-h720dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DesktopModelFailureTest {
    private val missing = """pi-ai provider "sample" has no configured model "Atlas""""

    @Test fun dshDiagnosticsHaveDistinctCausesAndNextSteps() {
        val cases = mapOf(
            missing to DesktopFailureHint.Model,
            """provider "sample" has no available models""" to DesktopFailureHint.Model,
            "Select an available model before sending a message." to DesktopFailureHint.Model,
            """pi-ai adapter does not own provider "sample"""" to DesktopFailureHint.Model,
            """no adapter registered for provider "sample"""" to DesktopFailureHint.Model,
            """llm-pi-ai: no credential for provider route "sample"""" to DesktopFailureHint.Key,
            """llm-deepseek: no API key for provider route "sample"""" to DesktopFailureHint.Key,
            "provider credentials are unavailable" to DesktopFailureHint.Key,
            "llm-pi-ai: the API key resolved from EXAMPLE is blank" to DesktopFailureHint.Key,
            """Model "Atlas" does not support image input.""" to DesktopFailureHint.ImageInput,
            """pi-ai provider "sample" model "Atlas" does not support reasoning effort "high"""" to DesktopFailureHint.Effort,
            """workspace "archive" not found""" to DesktopFailureHint.Workspace,
            "session search is unavailable: this deployment does not mount @deepseek-ai/dsh-session-query" to DesktopFailureHint.Search,
        )
        for ((message, expected) in cases) {
            val actual = requireNotNull(desktopFailureHint("", message)) { message }
            assertEquals(message, expected, actual)
            assertEquals(message, expected != DesktopFailureHint.Workspace && expected != DesktopFailureHint.Search, actual.chooseModel)
            assertEquals(message, message == missing, actual.labelFor(message) == R.string.desktop_model_not_configured)
        }
        for (code in listOf("session/provider-models-unavailable", "models/provider-models-unavailable",
            "session/model-unavailable", "UNKNOWN_MODEL", "NO_ADAPTER")) {
            assertEquals(code, DesktopFailureHint.Model, desktopFailureHint(code, null))
        }
        assertEquals(DesktopFailureHint.Key, desktopFailureHint("session/model-unavailable", "missing API key"))
        assertEquals(DesktopFailureHint.Workspace, desktopFailureHint("workspace/archived", missing))
        assertNull(desktopFailureHint("", "model response took longer than expected"))
    }

    @Test fun onlyListedProviderModelPairsAreSelectable() {
        // 两代 DSH 的 default 都可能指向不在 groups 的旧选择。同名模型仍可在其他服务商下使用。
        val data = Json.parseToJsonElement("""
            {"default":{"provider":"old","model":"atlas"},
             "groups":[{"id":"new","name":"New","models":[{"id":"atlas","name":"Atlas"}]}],
             "failures":[{"id":"old","name":"Old","message":"no configured model"}]}
        """).jsonObject
        val catalog = DesktopBridgeProtocol.parseCatalog(data)
        val picker = DesktopChatProjector.modelPicker(catalog, DesktopSessionState("demo"))
        assertNull(picker.selectedModel)
        assertEquals("new", picker.providerGroups.single().providerId)
        assertEquals("atlas", picker.providerGroups.single().models.single().modelId)
    }

    @Test fun transcriptAndRetryCardHideTheResponseUntilOpenedAndCopyIt() {
        DeviceModeScreens.initEnvironment()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val item = DesktopItem.TurnEnd(2, 0, 1, "error", missing, null)
        val notice = DesktopChatProjector.committed(listOf(item)).single()
        val rejected = mutableStateOf(false)
        var changed = 0
        var retried = 0
        var dismissed = 0
        val panel = Stage3TestPanel(activity, blur = false) {
            EtaAppOverlayHost {
                CompositionLocalProvider(LocalRemoteComposer provides RemoteComposer("...")) {
                    Column {
                        ChatMessageItem(notice, {}, {}, {}, false)
                        if (rejected.value) {
                            DesktopRejectedModelCard(DesktopBridgeException("session/model-unavailable", missing),
                                onModel = { changed++ }, onDismiss = { dismissed++ })
                        } else DesktopRetryCard(item.message, false, onModel = { changed++ }) { retried++ }
                    }
                }
            }
        }
        fun matching(text: String) = panel.nodes().filter { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.contains(text) }
        }
        fun click(id: Int) = panel.click(matching(activity.getString(id)).first())
        try {
            panel.advance(24)
            panel.capture("desktop-model-missing")
            assertTrue(matching("电脑上没有配置这个模型").isNotEmpty())
            assertTrue(matching("pi-ai").isEmpty())
            panel.click(matching("换个模型").single())
            assertEquals(1, changed)
            assertEquals(0, retried)
            rejected.value = true
            panel.advance(12)
            click(R.string.desktop_failure_choose)
            assertEquals(2, changed)
            click(R.string.action_close)
            assertEquals(1, dismissed)
            assertTrue(matching("pi-ai").isEmpty())
            click(R.string.desktop_failure_details)
            panel.advance(35)
            assertFalse(matching(missing).isEmpty())
            panel.capture("desktop-model-details", windows = true)
            click(R.string.desktop_failure_copy)
            val clipboard = activity.getSystemService(ClipboardManager::class.java)
            assertEquals(missing, clipboard?.primaryClip?.getItemAt(0)?.text?.toString())
            assertEquals(0, retried)
        } finally {
            panel.close()
            controller.pause().stop().destroy()
        }
    }
}
