package io.github.mangi.eta

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import io.github.mangi.eta.ui.app.AgentConversationStore
import io.github.mangi.eta.data.repository.*

/** This file is compiled against the pinned old checkout, never linked into the product. */
class SmokeDriver : Instrumentation() {
    override fun onCreate(arguments: Bundle) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        try {
            check(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk"))
            val app = targetContext
            CharacterRepository.initialize(app)
            ScheduledTaskRepository.init(app)
            ProviderRepository.init(app)
            seedConversations()
            kotlinx.coroutines.runBlocking {
                CharacterRepository.create(io.github.mangi.eta.agent.roleplay.CharacterCardCodec.create("Offline36"))
                ScheduledTaskRepository.saveTask(io.github.mangi.eta.data.model.ScheduledTask(
                    "upgrade", "Offline36", "Demo", enabled = false))
                ProviderRepository.ensureBuiltInsMerged()
                val ids = ProviderRepository.allProviders().map { it.id }.toSet()
                check(ids.isNotEmpty())
                check(app.getSharedPreferences("eta_hub", 0).edit().putBoolean("onboarding_seen", true)
                    .putStringSet("smokeIds", ids).commit())
                check(AgentConversationStore.loadAllMessages(app, "crawl-a").size == 4)
                check(AgentConversationStore.loadAllMessages(app, "crawl-b").size == 1)
            }
            finish(Activity.RESULT_OK, Bundle().apply { putString("result", "OK") })
        } catch (e: Throwable) {
            finish(Activity.RESULT_CANCELED, Bundle().apply { putString("failure", e.javaClass.simpleName) })
        }
    }

    private fun seedConversations() {
        val app = targetContext
        val a = io.github.mangi.eta.ui.model.AgentChatHomeUiState(messages = listOf(
            io.github.mangi.eta.ui.model.UserMessageUi("u1", "帮我查一下明天的天气"),
            io.github.mangi.eta.ui.model.AgentMessageUi("a1", "明天多云转晴，最高 18 度。\n\n- 早上带件外套\n- 下午适合出门"),
            io.github.mangi.eta.ui.model.UserMessageUi("u2", "再写一段 Kotlin 示例"),
            io.github.mangi.eta.ui.model.AgentMessageUi("a2", "```kotlin\nfun main() = println(\"hi\")\n```"),
        ), input = "", isStreaming = false, thinkingEnabled = false)
        val b = a.copy(messages = listOf(io.github.mangi.eta.ui.model.UserMessageUi("b1", "旅行行程规划")))
        kotlinx.coroutines.runBlocking {
            AgentConversationStore.save(app, "crawl-a", mapOf("crawl-a" to a, "crawl-b" to b),
                mapOf("crawl-a" to "明天的天气", "crawl-b" to "旅行行程"), mapOf("crawl-a" to 2L, "crawl-b" to 1L))
        }
    }

}
