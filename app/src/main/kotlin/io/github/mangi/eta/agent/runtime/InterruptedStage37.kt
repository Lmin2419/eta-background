package io.github.mangi.eta.agent.runtime

import android.content.Context
import androidx.annotation.StringRes
import androidx.core.content.edit
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.model.AgentUnifiedOperationCatalog

/** Reflect durable evidence only. Never restore an input grant or replay a tool call. */
internal enum class InterruptedStage37(@StringRes val label: Int, @StringRes val hint: Int) {
    Before(R.string.conversation_recovery_before, R.string.resume_hint_before),
    Streaming(R.string.conversation_recovery_stream, R.string.resume_hint_stream),
    Tool(R.string.conversation_recovery_tool, R.string.resume_hint_tool),
    Recorded(R.string.conversation_recovery_recorded, R.string.resume_hint_recorded),
    Saving(R.string.conversation_recovery_saving, R.string.resume_hint_saving),
    Paused(R.string.conversation_recovery_paused, R.string.resume_hint_paused),
    Confirm(R.string.conversation_recovery_confirm, R.string.resume_hint_confirm),
    Phone(R.string.conversation_recovery_phone, R.string.resume_hint_phone);

    companion object {
        private const val PAUSES = "eta_interrupted_pauses"
        private val phone = AgentUnifiedOperationCatalog.observationBound +
            setOf("operate_screen", "launch_app", "open_uri", "open_system_panel")
        private val confirm = setOf("request_user_input", "ask_user", "request_confirmation", "wait_for_user")

        fun rememberPause(context: Context, runId: String, paused: Boolean) {
            context.getSharedPreferences(PAUSES, Context.MODE_PRIVATE).edit {
                if (paused) putBoolean(runId, true) else remove(runId)
            }
        }

        fun describe(context: Context, runId: String, events: List<AgentEvent>, reason: String?): String {
            val paused = context.getSharedPreferences(PAUSES, Context.MODE_PRIVATE).getBoolean(runId, false)
            val stage = at(events, paused)
            return buildString {
                appendLine(context.getString(stage.label))
                ProcessExitReasons.text(reason)?.let { appendLine(context.getString(it)) }
                append(context.getString(stage.hint, context.getString(R.string.conversation_recovery_continue)))
            }
        }

        fun at(events: List<AgentEvent>, paused: Boolean): InterruptedStage37 {
            val pending = mutableMapOf<String, String>()
            var last = Before
            for (event in events) {
                when (event) {
                    is AgentEvent.ToolStarted -> pending[event.toolCallId] = event.name
                    is AgentEvent.HostedToolStarted -> pending[event.toolCallId] = event.name
                    is AgentEvent.ToolFinished -> {
                        pending.remove(event.toolCallId)
                        // A locally gated operation returned a result without executing.
                        // Use the recorded code only, never infer a grant from screen text.
                        last = if (event.failureCode == "USER_CONFIRMATION_REQUIRED") Confirm else Recorded
                    }
                    is AgentEvent.HostedToolFinished -> { pending.remove(event.toolCallId); last = Recorded }
                    is AgentEvent.AssistantBlockDelta -> last = Streaming
                    is AgentEvent.RunFinished -> last = Saving
                    else -> Unit
                }
            }
            return when {
                pending.values.any { it in confirm } -> Confirm
                paused -> Paused
                pending.values.any { it in phone || it.startsWith("screen_") } -> Phone
                pending.isNotEmpty() -> Tool
                else -> last
            }
        }
    }
}
