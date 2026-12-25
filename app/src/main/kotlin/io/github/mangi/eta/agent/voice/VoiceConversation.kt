package io.github.mangi.eta.agent.voice

import android.content.Context
import android.content.SharedPreferences

internal object VoiceConversation {
    const val CONTINUOUS = "continuous"
    const val TAP_HINT = "interrupt_hint"
    const val SILENCE_MS = 8_000L

    fun preferences(context: Context): SharedPreferences =
        context.getSharedPreferences("assistant_voice", Context.MODE_PRIVATE)

    fun permitted(visible: Boolean, locked: Boolean, calling: Boolean, busy: Boolean): Boolean =
        visible && !locked && !calling && !busy

    enum class Reply { Close, TapRequired, Ask }

    fun reply(text: String): Reply {
        val normalized = text.trim().trimEnd('。', '！', '？', '.', '!', '?', ',', '，').trim().lowercase()
        return when (normalized) {
            "好了", "没事了", "沒事了", "that's all", "that’s all", "never mind" -> Reply.Close
            "好", "好的", "确认", "確認", "是", "同意", "可以", "行", "yes", "ok", "okay", "confirm" -> Reply.TapRequired
            else -> Reply.Ask
        }
    }
}
