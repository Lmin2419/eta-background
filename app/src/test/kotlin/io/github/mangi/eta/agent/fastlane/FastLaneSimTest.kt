package io.github.mangi.eta.agent.fastlane

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * 22 号方案第 1a 期：开发机上的路线执行模拟（[FastLaneSim]）。题目是 etax/llama/bench 下的 cases.jsonl（21 个任务）
 * 和 lane_holdout.jsonl（11 个留出任务），路线在 routes.json。
 *
 * 只用对名字（不跑模型）时每次都跑，并守住「点错 0 次」。设了 PXP_BENCH_LIB 和 PXP_LANE_MODELS（GGUF 路径，`:` 分开）时，
 * 再给每个模型跑一遍「名字对不上时让小模型挑」。报告写到 PXP_LANE_OUT（默认 build/reports/fast-lane/sim.json），
 * 摘要打印到标准输出。
 */
@RunWith(RobolectricTestRunner::class)
class FastLaneSimTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "etax").isDirectory }
    private val bench = File(root, "etax/llama/bench")

    private fun tasks(file: String): List<Pair<String, List<JSONObject>>> {
        val steps = File(bench, file).readLines().filter { it.isNotBlank() }.map(::JSONObject)
        val order = steps.map { it.optString("task") }.distinct()
        return order.map { task -> task to steps.filter { it.optString("task") == task } }
    }

    private fun runAll(lane: FastLane): List<FastLaneSim.Result> {
        val routes = JSONObject(File(bench, "routes.json").readText())
        val sim = FastLaneSim(lane)
        return (tasks("cases.jsonl").map { it to false } + tasks("lane_holdout.jsonl").map { it to true }).map { (pair, holdout) ->
            val (task, steps) = pair
            val route = routes.getJSONObject(task)
            val blind = requireNotNull(FastRoute.parse(route.getJSONArray("blind"))) { task }
            sim.run(task, steps, blind, route.getJSONArray("exact"), holdout)
        }
    }

    @Test fun routesRunOnTheBenchScreensWithoutWrongTaps() {
        val results = runAll(FastLane())
        val report = JSONObject().put("rules", summary("只对名字", results))
        val modelsEnv = System.getenv("PXP_LANE_MODELS")
        val lib = System.getenv("PXP_BENCH_LIB")
        if (!lib.isNullOrBlank() && !modelsEnv.isNullOrBlank()) {
            System.load(File(lib).absolutePath)
            val threads = System.getenv("PXP_BENCH_THREADS")?.toIntOrNull() ?: Runtime.getRuntime().availableProcessors()
            val models = JSONArray()
            for (path in modelsEnv.split(':').filter { it.isNotBlank() }) {
                HostPicker.open(File(path), threads).use { picker ->
                    val withModel = runAll(FastLane(picker))
                    models.put(summary("对名字 + ${File(path).name}", withModel).put("picks", JSONArray(picker.log)))
                }
            }
            report.put("models", models)
        }
        val out = File(System.getenv("PXP_LANE_OUT") ?: "build/reports/fast-lane/sim.json")
        out.absoluteFile.parentFile?.mkdirs()
        out.writeText(report.toString(1))
        val wrong = results.flatMap { it.wrong }
        assertEquals("只对名字时不该点错：$wrong", 0, wrong.size)
        // 防倒退：2026-12-22 定下规则时练习题 83 → 47 轮、留出题 40 → 26 轮。改规则后变多了要先弄清为什么。
        val seen = results.filter { !it.holdout }.sumOf { it.laneRounds }
        val holdout = results.filter { it.holdout }.sumOf { it.laneRounds }
        assertTrue("练习题大模型轮数 $seen > 47", seen <= 47)
        assertTrue("留出题大模型轮数 $holdout > 26", holdout <= 26)
    }

    private fun summary(title: String, results: List<FastLaneSim.Result>): JSONObject {
        val json = JSONObject().put("title", title)
        for ((name, group) in listOf("seen" to results.filter { !it.holdout }, "holdout" to results.filter { it.holdout })) {
            val ms = group.flatMap { it.decideMs }.sorted()
            fun pct(f: Double) = if (ms.isEmpty()) 0.0 else ms[((ms.size - 1) * f).toInt()]
            val reasons = group.flatMap { it.handBacks }.groupingBy { it }.eachCount()
            val part = JSONObject()
                .put("tasks", group.size)
                .put("actions", group.sumOf { it.actions })
                .put("baseline_rounds", group.sumOf { it.baselineRounds })
                .put("lane_rounds", group.sumOf { it.laneRounds })
                .put("local_actions", group.sumOf { it.localActions })
                .put("skips", group.sumOf { it.skips })
                .put("hand_backs", JSONObject(reasons as Map<*, *>))
                .put("wrong", JSONArray(group.flatMap { it.wrong }))
                .put("extra_scrolls", group.sumOf { it.extraScrolls })
                .put("tasks_without_hand_back", group.count { it.handBacks.isEmpty() && it.wrong.isEmpty() })
                .put("decide_ms_median", pct(0.5)).put("decide_ms_p90", pct(0.9)).put("decide_ms_max", ms.lastOrNull() ?: 0.0)
                .put("model_calls", group.sumOf { it.modelCalls }).put("model_ms", group.sumOf { it.modelMs })
                .put("results", JSONArray(group.map { it.toJson() }))
            json.put(name, part)
            println("[$title · $name] 任务 ${group.size}，动作 ${part.getInt("actions")}；大模型轮数 每步都问 ${part.getInt("baseline_rounds")} → " +
                "路线 ${part.getInt("lane_rounds")}；本地做了 ${part.getInt("local_actions")} 步，跳过 ${part.getInt("skips")}；" +
                "交回 $reasons；点错 ${group.sumOf { it.wrong.size }}；多滑 ${part.getInt("extra_scrolls")}；" +
                "一次没交回的任务 ${part.getInt("tasks_without_hand_back")}；决策耗时 中位 %.2f / 九成 %.2f / 最长 %.2f 毫秒；模型 %d 次 %.0f 毫秒"
                    .format(pct(0.5), pct(0.9), ms.lastOrNull() ?: 0.0, part.getInt("model_calls"), part.getDouble("model_ms")))
        }
        return json
    }
}
