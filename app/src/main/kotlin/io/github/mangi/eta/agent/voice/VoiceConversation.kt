package io.github.mangi.eta.agent.voice

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.delay

internal object VoiceConversation {
    const val CONTINUOUS = "continuous"
    const val TAP_HINT = "interrupt_hint"
    const val SILENCE_MS = 8_000L

    fun preferences(context: Context): SharedPreferences =
        context.getSharedPreferences("assistant_voice", Context.MODE_PRIVATE)

    enum class Access { Allowed, Busy, Closed }

    // 手动开始只放宽亮屏下的锁屏条件，自动续听和播报时的探测始终检查锁屏。
    fun access(visible: Boolean, interactive: Boolean, locked: Boolean, calling: Boolean,
        busy: Boolean, manual: Boolean): Access = when {
        !visible || !interactive || (locked && !manual) -> Access.Closed
        calling || busy -> Access.Busy
        else -> Access.Allowed
    }

    fun permitted(visible: Boolean, locked: Boolean, calling: Boolean, busy: Boolean): Boolean =
        access(visible, true, locked, calling, busy, manual = false) == Access.Allowed

    /** AudioRecord.release 之后系统的录音清单可能晚几帧更新。每次重查也检查面板和会话。 */
    suspend fun awaitMicrophone(probe: () -> Access, pause: suspend (Long) -> Unit = { delay(it) }): Access {
        repeat(10) {
            val access = probe()
            if (access != Access.Busy) return access
            pause(40L)
        }
        return probe()
    }

    enum class Reply { Close, TapRequired, Ask }

    fun reply(text: String, interruptedRun: Boolean = false): Reply {
        if (interruptedRun) return Reply.TapRequired
        val normalized = text.trim().trimEnd('。', '！', '？', '.', '!', '?', ',', '，').trim().lowercase()
        return when (normalized) {
            "好了", "没事了", "沒事了", "that's all", "that’s all", "never mind" -> Reply.Close
            "好", "好的", "确认", "確認", "是", "同意", "可以", "行", "yes", "ok", "okay", "confirm" -> Reply.TapRequired
            else -> Reply.Ask
        }
    }
}
