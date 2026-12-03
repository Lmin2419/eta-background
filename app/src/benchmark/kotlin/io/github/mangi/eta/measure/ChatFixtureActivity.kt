package io.github.mangi.eta.measure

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
            label.text = "500 fixture messages ready"
        }
    }
}
