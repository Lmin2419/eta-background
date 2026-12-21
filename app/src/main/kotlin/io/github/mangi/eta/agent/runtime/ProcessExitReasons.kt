package io.github.mangi.eta.agent.runtime

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import androidx.annotation.StringRes
import io.github.mangi.eta.R

/**
 * 31.2：任务被中断时，查 Android 记下的主进程退出原因，在「任务已中断」提示后面写明为什么。
 *
 * 会话里只存稳定的代号（`exit:low_memory` 这种，放在中断提示的 detail 里），显示时再按当前语言翻成文字。
 */
internal object ProcessExitReasons {
    const val PREFIX = "exit:"

    /** 退出时刻允许比任务最后一次落盘早这么多（两边时钟取的时机不同）。 */
    private const val SLACK_MS = 1_000L

    data class Exit(val process: String?, val timestamp: Long, val reason: Int)

    /** 任务最后一次落盘在 [since]（毫秒时间戳）之后，主进程第一次退出的原因；查不到返回 null。 */
    fun forInterruptedRun(context: Context, since: Long): String? {
        val manager = context.getSystemService(ActivityManager::class.java) ?: return null
        val exits = runCatching { manager.getHistoricalProcessExitReasons(context.packageName, 0, 16) }
            .getOrNull() ?: return null
        return pick(exits.map { Exit(it.processName, it.timestamp, it.reason) }, context.packageName, since)
    }

    internal fun pick(exits: List<Exit>, mainProcess: String, since: Long): String? {
        val exit = exits.filter { it.process == mainProcess && it.timestamp >= since - SLACK_MS }
            .minByOrNull { it.timestamp } ?: return null
        return code(exit.reason)?.let { PREFIX + it }
    }

    internal fun code(reason: Int): String? = when (reason) {
        ApplicationExitInfo.REASON_LOW_MEMORY -> "low_memory"
        ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE -> "crash"
        ApplicationExitInfo.REASON_ANR -> "anr"
        ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_USER_STOPPED -> "user"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE, ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE,
        ApplicationExitInfo.REASON_PACKAGE_UPDATED -> "restart"
        ApplicationExitInfo.REASON_SIGNALED, ApplicationExitInfo.REASON_OTHER, ApplicationExitInfo.REASON_FREEZER,
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE, ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "system"
        // 自己退出、初始化失败、原因不明：不猜。
        else -> null
    }

    @StringRes
    fun text(detail: String?): Int? = when (detail?.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)) {
        "low_memory" -> R.string.interrupted_reason_low_memory
        "crash" -> R.string.interrupted_reason_crash
        "anr" -> R.string.interrupted_reason_anr
        "user" -> R.string.interrupted_reason_user
        "restart" -> R.string.interrupted_reason_restart
        "system" -> R.string.interrupted_reason_system
        else -> null
    }

    /** 导出 Markdown 用：代号 → 当前语言的文字。 */
    fun labels(context: Context): Map<String, String> =
        listOf("low_memory", "crash", "anr", "user", "restart", "system").associate { code ->
            val key = PREFIX + code
            key to context.getString(checkNotNull(text(key)))
        }
}
