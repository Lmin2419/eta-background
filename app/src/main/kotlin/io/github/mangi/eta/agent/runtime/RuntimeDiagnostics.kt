package io.github.mangi.eta.agent.runtime

import android.app.NotificationManager
import android.content.Context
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
                val file = java.io.File(context.filesDir, RUN_DIGESTS_FILE)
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
            .put("fast_rounds", summary.fastRounds).put("fast_model_ms", summary.fastModelMs)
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

    /** 22 号方案第 0a 期：最近几次运行里，模型一共花了多久，其中快手层能接的轮花了多久。 */
    data class FastTotals(val runs: Int, val modelMs: Long, val fastRounds: Int, val fastModelMs: Long) {
        val percent: Int get() = if (modelMs > 0) (fastModelMs * 100 / modelMs).toInt() else 0
    }

    /** 只算带了 `fast_rounds` 的记录（这一版之后的运行）；一条都没有时返回 null。 */
    internal fun fastTotals(runs: JSONArray): FastTotals? {
        val counted = (0 until runs.length()).mapNotNull { runs.optJSONObject(it) }.filter { it.has("fast_rounds") }
        if (counted.isEmpty()) return null
        return FastTotals(
            runs = counted.size,
            modelMs = counted.sumOf { it.optLong("model_ms").coerceAtLeast(0) },
            fastRounds = counted.sumOf { it.optInt("fast_rounds").coerceAtLeast(0) },
            fastModelMs = counted.sumOf { it.optLong("fast_model_ms").coerceAtLeast(0) },
        )
    }

    fun fastTotals(context: Context): FastTotals? = fastTotals(synchronized(this) { recentRuns(context) })

    private fun recentRuns(context: Context): JSONArray =
        runCatching { JSONArray(java.io.File(context.filesDir, RUN_DIGESTS_FILE).readText()) }.getOrNull() ?: JSONArray()

    @Synchronized fun storageUsage(context: Context): io.github.mangi.eta.core.StorageUsage {
        val files = listOf(java.io.File(context.filesDir, RUN_DIGESTS_FILE)) +
            com.eta.shadow.EngineJournal.storedFiles(context)
        return io.github.mangi.eta.core.StorageUsage.of(files.filter { it.isFile })
    }

    @Synchronized fun clearStoredLogs(context: Context) {
        com.eta.shadow.EngineJournal.clear(context)
        java.nio.file.Files.deleteIfExists(java.io.File(context.filesDir, RUN_DIGESTS_FILE).toPath())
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
            .put("model", Build.MODEL)
            .put("physicalDisplayOn", context.getSystemService(android.hardware.display.DisplayManager::class.java)
                .getDisplay(android.view.Display.DEFAULT_DISPLAY)?.state == android.view.Display.STATE_ON)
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
