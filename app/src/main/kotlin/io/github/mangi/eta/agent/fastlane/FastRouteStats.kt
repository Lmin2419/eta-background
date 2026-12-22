package io.github.mangi.eta.agent.fastlane

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.io.File

/**
 * 22 号方案第 1c 期：「按路线操作」用了几次、走完几次、大约省了几轮、停下最多的原因。
 * 只有计数，不记步骤名字和屏幕内容；只存在应用私有目录 `files/fastlane/routes.json`。
 */
internal object FastRouteStats {
    data class Totals(val runs: Int = 0, val completed: Int = 0, val steps: Int = 0, val roundsSaved: Int = 0,
                      val reasons: Map<String, Int> = emptyMap()) {
        /** 停下最多的那个原因。 */
        val topReason: Pair<String, Int>? get() = reasons.maxByOrNull { it.value }?.toPair()
    }

    @Volatile private var file: File? = null
    private val lock = Any()
    private val version = MutableStateFlow(0)
    val changes: StateFlow<Int> get() = version

    fun init(context: Context) {
        if (file == null) file = File(File(context.applicationContext.filesDir, "fastlane"), "routes.json")
    }

    internal fun useFileForTest(target: File?) { file = target }

    /** [result] 是 `run_route` 的返回；参数写错（没有 `steps_total`）的不算一次。 */
    fun record(result: JSONObject) {
        val target = file ?: return
        if (!result.has("steps_total")) return
        synchronized(lock) {
            val next = add(read(target), result)
            runCatching {
                target.parentFile?.mkdirs()
                target.writeText(JSONObject()
                    .put("runs", next.runs).put("completed", next.completed).put("steps", next.steps)
                    .put("rounds_saved", next.roundsSaved).put("reasons", JSONObject(next.reasons)).toString())
            }
        }
        version.value++
    }

    fun totals(): Totals = file?.let { target -> synchronized(lock) { read(target) } } ?: Totals()

    fun clear() {
        synchronized(lock) { runCatching { file?.delete() } }
        version.value++
    }

    /** 逐步做时每一步要问一轮；一次路线只问一轮，所以省的是真正动过手的步数减一。跳过的、只是等的不算。 */
    internal fun add(old: Totals, result: JSONObject): Totals {
        val done = result.optJSONArray("done")
        val acted = (0 until (done?.length() ?: 0)).count { i ->
            done?.optJSONObject(i)?.optString("did").let { it != "skip" && it != "wait" }
        }
        val reason = result.optString("reason").takeIf { it.isNotBlank() && !result.optBoolean("completed") }
        return old.copy(
            runs = old.runs + 1,
            completed = old.completed + if (result.optBoolean("completed")) 1 else 0,
            steps = old.steps + acted,
            roundsSaved = old.roundsSaved + (acted - 1).coerceAtLeast(0),
            reasons = if (reason == null) old.reasons else old.reasons + (reason to (old.reasons[reason] ?: 0) + 1),
        )
    }

    private fun read(target: File): Totals = runCatching {
        if (!target.exists()) return Totals()
        val json = JSONObject(target.readText())
        val reasons = json.optJSONObject("reasons") ?: JSONObject()
        Totals(json.optInt("runs"), json.optInt("completed"), json.optInt("steps"), json.optInt("rounds_saved"),
            reasons.keys().asSequence().associateWith { reasons.optInt(it) })
    }.getOrDefault(Totals())
}
