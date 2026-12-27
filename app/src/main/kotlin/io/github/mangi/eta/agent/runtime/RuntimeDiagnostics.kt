package io.github.mangi.eta.agent.runtime

import android.hardware.display.DisplayManager
import android.provider.Settings
import android.view.Display
import io.github.mangi.eta.agent.overlay.OverlaySignalHistory
import io.github.mangi.eta.core.StorageUsage
import io.github.mangi.eta.ui.app.EtaRefreshRate
import java.io.File
import java.nio.file.Files
import android.app.NotificationManager
import android.content.Context
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.agent.device.VendorSettings
import android.os.Build
import android.os.SystemClock
import com.eta.shadow.ShadowTools
import io.github.mangi.eta.BuildConfig
import org.json.JSONArray
import org.json.JSONObject

/** Bounded, explicitly allowlisted diagnostics. No prompts, package names, IDs, keys or screenshots. */
internal object RuntimeDiagnostics {
    private data class Entry(val elapsed: Long, val event: String, val state: String)
    private val events = ArrayDeque<Entry>()
    private val states = setOf("ready", "acknowledged", "retrying", "WaitingForApp", "ReleasingScreen",
        "OpeningApp", "RestoringDisplay", "checkpoint_failed")

    /** 悬浮胶囊的窗口上一次加上了没有：只有窗口类型或异常类名，不含任务内容。 */
    @Volatile var lastCapsule: String? = null
    @Volatile var phonePlacement: String? = null
    @Volatile var desktopPlacement: String? = null
    /** 手指按到胶囊上几次、点成了几次。按到了却点不成，是中途被打断；一次都没按到，是点击没送到这里。 */
    @Volatile var capsulePresses = 0
    @Volatile var capsuleTaps = 0

    @Synchronized fun record(event: String, state: String) {
        if (event !in setOf("screen_phase", "screen_cleanup", "entry_persistence") || state !in states) return
        events.addLast(Entry(SystemClock.elapsedRealtime(), event, state))
        while (events.size > 120) events.removeFirst()
    }

    /**
     * 最近 20 次运行的数字（etax/design/10 第零期）：轮数、模型与工具用时、最慢的 3 个工具、失败的工具调用数、
     * 交卷前自检次数、结尾是否像放弃了。只记数字和工具名，不记参数、对话内容或结果；存在应用私有目录的一个小 JSON 里。
     */
    fun recordRun(context: Context, summary: RunPerformanceSummary, outcome: String, gaveUp: Boolean) {
        runCatching {
            synchronized(this) {
                val file = File(context.filesDir, RUN_DIGESTS_FILE)
                val existing = runCatching { file.readText() }.getOrNull()
                file.writeText(appendRunDigest(existing, runDigest(summary, outcome, gaveUp, System.currentTimeMillis())))
            }
        }
    }

    internal fun runDigest(summary: RunPerformanceSummary, outcome: String, gaveUp: Boolean, atMillis: Long): JSONObject =
        JSONObject()
            .put("at", atMillis / 60_000L * 60_000L)
            .put("outcome", outcome.takeIf { it in setOf("ok", "failed", "cancelled") } ?: "failed")
            .put("elapsed_ms", summary.elapsedMs).put("model_ms", summary.modelMs).put("tools_ms", summary.toolsMs)
            .put("requests", summary.requests).put("retries", summary.retries)
            .put("tool_calls", summary.toolCalls).put("failed_tools", summary.failedTools)
            .put("completion_reviews", summary.completionReviews).put("gave_up", gaveUp)
            .put("failure_codes", JSONObject(summary.failureCodes.entries.sortedByDescending { it.value }.take(5)
                .associate { it.key to it.value }))
            .put("gui_rounds", summary.guiRounds).put("observe_only_rounds", summary.observeOnlyRounds)
            .put("stale", summary.staleFailures)
            .put("screen_model_ms", summary.toolTimingsMs["screen_model"] ?: 0L)
            .put("avg_input_tokens", summary.avgInputTokens).put("avg_cached_tokens", summary.avgCachedTokens)
            .put("slow_tools", JSONArray().apply {
                summary.slowTools.take(3).forEach { put(JSONObject().put("name", it.name).put("elapsed_ms", it.elapsedMs)) }
            })

    /** 追加一条，只留最近 [limit] 条；旧文件坏了就从空的开始。 */
    internal fun appendRunDigest(existing: String?, digest: JSONObject, limit: Int = RUN_DIGEST_LIMIT): String {
        val runs = runCatching { JSONArray(existing.orEmpty()) }.getOrNull() ?: JSONArray()
        runs.put(digest)
        val kept = JSONArray()
        for (index in maxOf(0, runs.length() - limit) until runs.length()) kept.put(runs.get(index))
        return kept.toString()
    }

    private fun recentRuns(context: Context): JSONArray =
        runCatching { JSONArray(File(context.filesDir, RUN_DIGESTS_FILE).readText()) }.getOrNull() ?: JSONArray()

    @Synchronized fun storageUsage(context: Context): StorageUsage {
        val files = listOf(File(context.filesDir, RUN_DIGESTS_FILE)) +
            com.eta.shadow.EngineJournal.storedFiles(context)
        return StorageUsage.of(files.filter { it.isFile })
    }

    @Synchronized fun clearStoredLogs(context: Context) {
        com.eta.shadow.EngineJournal.clear(context)
        Files.deleteIfExists(File(context.filesDir, RUN_DIGESTS_FILE).toPath())
        events.clear()
    }

    private const val RUN_DIGESTS_FILE = "run_digests.json"
    private const val RUN_DIGEST_LIMIT = 20

    fun snapshot(context: Context, engineSnapshot: () -> JSONObject = ShadowTools::diagnosticSnapshot): String {
        val entries = synchronized(this) { events.toList() }
        val manager = context.getSystemService(NotificationManager::class.java)
        return JSONObject()
            .put("version", BuildConfig.VERSION_NAME)
            .put("versionCode", BuildConfig.VERSION_CODE)
            .put("sdk", Build.VERSION.SDK_INT)
            .put("manufacturer", Build.MANUFACTURER)
            .apply { if (VendorSettings.isVivo()) put("vivo", VendorSettings.diagnostics(context)) }
            .put("model", Build.MODEL)
            .put("brand", Build.BRAND)
            .put("release", Build.VERSION.RELEASE)
            .apply {
                val evidence = HarmonyContainer.evidence(context)
                put("containerStore", evidence.store)
                put("containerBrowser", evidence.browser)
                put("vendorKeys", JSONArray(evidence.vendorKeys))
            }
            .put("physicalDisplayOn", context.getSystemService(DisplayManager::class.java)
                .getDisplay(Display.DEFAULT_DISPLAY)?.state == Display.STATE_ON)
            .put("harmonyContainer", HarmonyContainer.active(context))
            .put("overlayAllowed", Settings.canDrawOverlays(context))
            .put("capsuleOwnsProgress", AgentExecutionService.capsuleOwnsTaskSurface(context))
            .put("lastCapsule", phonePlacement ?: lastCapsule ?: "never")
            .put("overlaySignals", OverlaySignalHistory.local.snapshot())
            .put("desktopCapsule", desktopPlacement ?: "never")
            .put("capsulePresses", capsulePresses).put("capsuleTaps", capsuleTaps)
            .put("refreshRate", EtaRefreshRate.snapshot(context))
            .put("notificationsEnabled", AgentExecutionService.taskNotificationsEnabled(context))
            .put("liveUpdatesAllowed", if (AgentExecutionService.usesSystemTaskSurface())
                runCatching { manager.canPostPromotedNotifications() }.getOrDefault(false) else false)
            .put("liveUpdateCards", JSONArray().apply {
                // 每条 PANG 通知的实况状态：申请了没有、合不合格、系统实际提升了没有（流体云排查用）。
                if (Build.VERSION.SDK_INT >= 36) runCatching {
                    manager.activeNotifications.forEach { active ->
                        AgentExecutionService.liveUpdateState(context, active.id)?.let { put(it) }
                    }
                }
            })
            .put("engine", engineSnapshot())
            .put("engineHistory", com.eta.shadow.EngineJournal.snapshot(context))
            .put("recentRuns", recentRuns(context))
            .put("crashes", JSONArray(LocalCrashLog(context).records().map(CrashRecord::json)))
            .put("startups", JSONArray(StartupLog(context).records().map(StartupRecord::json)))
            .put("events", JSONArray().apply {
                entries.forEach { put(JSONObject().put("elapsedMs", it.elapsed).put("event", it.event).put("state", it.state)) }
            }).toString(2)
    }
}
