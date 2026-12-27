package io.github.mangi.eta.agent.runtime

import android.app.Application
import android.content.res.Configuration
import io.github.mangi.eta.R
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class RecoveryHints38Test {
    @Test fun eachCheckpointShowsItsOwnNextStepAlongsideTheOriginalStatusAndExitReason() {
        val app = RuntimeEnvironment.getApplication()
        val stages = mapOf(
            InterruptedStage37.Before to emptyList(),
            InterruptedStage37.Streaming to listOf(
                AgentEvent.AssistantBlockDelta(1, AgentEvent.AssistantBlockKind.TEXT, 0, 2, "片段")),
            InterruptedStage37.Tool to listOf(AgentEvent.ToolStarted(1, "a", "lookup", "")),
            InterruptedStage37.Recorded to listOf(AgentEvent.ToolFinished(1, "a", "lookup", "ok", 0, 0)),
            InterruptedStage37.Saving to listOf(AgentEvent.RunFinished(1, 2)),
            InterruptedStage37.Paused to emptyList(),
            InterruptedStage37.Confirm to listOf(AgentEvent.ToolStarted(1, "a", "ask_user", "")),
            InterruptedStage37.Phone to listOf(AgentEvent.ToolStarted(1, "a", "tap", "")),
        )
        assertEquals(InterruptedStage37.entries.toSet(), stages.keys)
        for (tag in listOf("en", "zh-Hans", "zh-Hant")) {
            val context = app.createConfigurationContext(Configuration(app.resources.configuration).apply {
                setLocale(Locale.forLanguageTag(tag))
            })
            val action = context.getString(R.string.conversation_recovery_continue)
            val nextSteps = mutableSetOf<String>()
            stages.forEach { (stage, events) ->
                val id = "recovery-hint-$tag-$stage"
                InterruptedStage37.rememberPause(context, id, stage == InterruptedStage37.Paused)
                try {
                    val plain = InterruptedStage37.describe(context, id, events, null).lines()
                    assertEquals(2, plain.size)
                    assertEquals(context.getString(stage.label), plain.first())
                    assertTrue(plain.last().contains(action))
                    assertTrue(nextSteps.add(plain.last()))
                    val detailed = InterruptedStage37.describe(context, id, events, "exit:low_memory").lines()
                    assertEquals(listOf(plain.first(), context.getString(R.string.interrupted_reason_low_memory),
                        plain.last()), detailed)
                } finally {
                    InterruptedStage37.rememberPause(context, id, false)
                }
            }
        }
    }
}
