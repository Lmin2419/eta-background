package io.github.mangi.eta.measure

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import kotlinx.coroutines.flow.MutableStateFlow
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.agent.overlay.CameraHole
import io.github.mangi.eta.agent.overlay.DesktopCapsuleTask
import io.github.mangi.eta.agent.overlay.DesktopTaskCapsule
import io.github.mangi.eta.agent.overlay.IslandPlan
import io.github.mangi.eta.agent.remote.DesktopBridge
import io.github.mangi.eta.agent.remote.DesktopItem
import io.github.mangi.eta.agent.remote.DesktopSessionState
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.ui.app.AgentAppRoot
import io.github.mangi.eta.ui.app.AgentAppTheme
import io.github.mangi.eta.ui.navigation.AppRoute
import android.os.Bundle
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.ui.app.AgentConversationStore
import io.github.mangi.eta.ui.app.hub.Onboarding
import io.github.mangi.eta.ui.model.AgentChatHomeUiState
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import kotlinx.coroutines.launch

/** Only installed in the isolated benchmark application. Never send the synthetic messages. */
class ChatFixtureActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        when (intent.getStringExtra("fixture")) {
            "desktop" -> return openDesktop()
            "island" -> return showIsland()
        }
        val label = TextView(this)
        setContentView(label)
        lifecycleScope.launch {
            val id = "benchmark-500"
            val history = List(500) { index ->
                val role = if (index % 2 == 0) "user" else "assistant"
                AgentModelClient.ConversationMessage(role = role, content = "Benchmark message $index",
                    messageId = "fixture-$index")
            }
            val messages = history.mapIndexed { index, line ->
                if (line.role == "user") UserMessageUi("fixture-$index", line.content.orEmpty())
                else AgentMessageUi("fixture-$index", line.content.orEmpty())
            }
            val state = AgentChatHomeUiState(messages = messages, history = history, journal = history,
                input = "", isStreaming = false, thinkingEnabled = false)
            AgentConversationStore.save(applicationContext, id, mapOf(id to state),
                mapOf(id to "Benchmark conversation"), mapOf(id to 1L))
            getSharedPreferences("eta_hub", MODE_PRIVATE).edit().putBoolean(Onboarding.PREF_SEEN, true)
                .remove("left_at").remove("left_in_chat").apply()
            HarmonyContainer.markAsked()
            label.text = "500 fixture messages ready"
        }
    }

    // Use the same offline session cache, navigation route and session sheet as the app.
    // The fixture can seed only local synthetic data. There is no network peer.
    private fun openDesktop() {
        val id = "fixture-desktop"
        val message = DesktopItem.User(1, 1, "fixture", "Desktop fixture message", 0, emptyList(), "user", null)
        val state = DesktopSessionState(id, items = listOf(message), cursor = 1, title = "Desktop fixture", loaded = true)
        val field = DesktopBridge::class.java.getDeclaredField("states").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val sessions = field.get(DesktopBridge) as MutableMap<String, MutableStateFlow<DesktopSessionState>>
        sessions[id] = MutableStateFlow(state)
        setContent {
            AgentAppTheme(AppearanceSettings(), applyInterfaceScale = true) {
                AgentAppRoot(initialRoute = AppRoute.DesktopChat(id))
            }
        }
    }

    // A deterministic camera cutout in the benchmark Activity lets the same real island
    // animate on AVDs without a cutout or permission to draw over other apps.
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    private fun showIsland() {
        val metrics = resources.displayMetrics
        val size = (16 * metrics.density).toInt()
        val cutout = CameraHole(metrics.widthPixels / 2, size * 2, size, size)
        // TaskIsland reports touch rectangles relative to its own top. This Activity
        // puts it below the status bar. Applying those rectangles to the whole window
        // would clip the real button, so use the existing mode without surface clipping.
        val plan = checkNotNull(IslandPlan.of(cutout, metrics.widthPixels, metrics.density, statusBar = 0))
            .copy(compactWindow = true)
        val tasks = listOf(DesktopCapsuleTask("fixture-desktop", "Benchmark island"))
        setContent {
            AgentAppTheme(AppearanceSettings(), applyInterfaceScale = true, couiOverlayHost = false) {
                var open by remember { mutableStateOf(false) }
                Box(Modifier.fillMaxSize().statusBarsPadding().semantics { testTagsAsResourceId = true }) {
                    DesktopTaskCapsule(tasks, open, onToggleExpanded = { open = !open },
                        onOpenTask = {}, onOpenList = {}, island = plan, fullscreen = false)
                }
            }
        }
    }
}
