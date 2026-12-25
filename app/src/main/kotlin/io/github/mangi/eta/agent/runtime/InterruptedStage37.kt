package io.github.mangi.eta.agent.runtime

import androidx.core.content.edit
import android.content.Context
import io.github.mangi.eta.R

/** Reflect durable evidence only. Never restore an input grant or replay a tool call. */
internal enum class InterruptedStage37(val label: Int) {
    Before(R.string.refine37_before),
    Streaming(R.string.refine37_stream),
    Tool(R.string.refine37_tool),
    Recorded(R.string.refine37_recorded),
    Saving(R.string.refine37_saving),
    Paused(R.string.refine37_paused),
    Confirm(R.string.refine37_confirm),
    Phone(R.string.refine37_phone);

    companion object {
        private const val PAUSES = "eta_interrupted_pauses"
        private val phone = setOf("operate_screen", "long_press_element", "tap", "tap_element", "swipe", "type_text", "press_key", "long_press", "scroll", "launch_app")
        private val confirm = setOf("request_user_input", "ask_user", "request_confirmation", "wait_for_user")

        fun rememberPause(context: Context, runId: String, paused: Boolean) {
            context.getSharedPreferences(PAUSES, Context.MODE_PRIVATE).edit {
                if (paused) putBoolean(runId, true) else remove(runId)
            }
        }

        fun describe(context: Context, runId: String, events: List<AgentEvent>, reason: String?): String {
            val paused = context.getSharedPreferences(PAUSES, Context.MODE_PRIVATE).getBoolean(runId, false)
            val status = context.getString(at(events, paused).label)
            return ProcessExitReasons.text(reason)?.let { status + "\n" + context.getString(it) } ?: status
        }

        fun at(events: List<AgentEvent>, paused: Boolean): InterruptedStage37 {
            val pending = mutableMapOf<String, String>()
            var last = Before
            for (event in events) {
                when (event) {
                    is AgentEvent.ToolStarted -> pending[event.toolCallId] = event.name
                    is AgentEvent.HostedToolStarted -> pending[event.toolCallId] = event.name
                    is AgentEvent.ToolFinished -> { pending.remove(event.toolCallId); last = Recorded }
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
