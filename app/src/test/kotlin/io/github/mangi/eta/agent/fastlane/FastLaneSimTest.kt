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

    /**
     * 第 2 期「做过一次就记住」：第一次每步都问（按标准答案做），[RouteTrail] 记下来；第二次直接交记下的路线。
     * 模拟里屏幕没变过，数字是上限；真机上界面改版、内容换了会交回。
     */
    @Test fun secondTimeFollowsWhatWasLearned() {
        val routes = JSONObject(File(bench, "routes.json").readText())
        val sim = FastLaneSim(FastLane())
        for ((file, limit) in listOf("cases.jsonl" to SECOND_SEEN, "lane_holdout.jsonl" to SECOND_HOLDOUT)) {
            var first = 0
            var second = 0
            var whole = 0
            val group = tasks(file)
            val wrong = mutableListOf<String>()
            for ((task, steps) in group) {
                val learned = learn(steps)
                if (learned?.whole == true) whole++
                val route = learned?.steps?.drop(1) ?: requireNotNull(FastRoute.parse(routes.getJSONObject(task).getJSONArray("blind")))
                val result = sim.run(task, steps, route, routes.getJSONObject(task).getJSONArray("exact"), holdout = true)
                first += result.baselineRounds
                second += result.laneRounds
                wrong += result.wrong
                println("[第二次] $task：${result.baselineRounds} → ${result.laneRounds} 轮；" +
                    "记住 ${learned?.let { FastRouteText.chain(it.steps) } ?: "没记成"}${if (learned?.whole == false) "（前半段）" else ""}；交回 ${result.handBacks}")
            }
            println("[第二次 · $file] ${group.size} 个任务：第一次每步都问 $first 轮 → 第二次 $second 轮；整条记住 $whole 个")
            assertEquals("照记住的路线走不该点错：$wrong", 0, wrong.size)
            assertTrue("$file 第二次 $second 轮 > $limit", second <= limit)
        }
    }

    /** 按标准答案一步步做一遍，像真的工具那样给 [RouteTrail] 看观察和动作。 */
    private fun learn(steps: List<JSONObject>): RouteTrail.Route? {
        val trail = RouteTrail()
        fun see(name: String, args: JSONObject, result: JSONObject) = trail.observe(
            io.github.mangi.eta.agent.model.AgentModelClient.ToolCall("c", name, args.toString()),
            io.github.mangi.eta.agent.model.AgentModelClient.ToolResult(result.toString()))
        see("launch_app", JSONObject().put("package_name", "com.example.app"), JSONObject().put("ok", true).put("package_name", "com.example.app"))
        for (step in steps) {
            see("observe_screen", JSONObject(), JSONObject().put("ok", true).put("ui_nodes", raw(step.optJSONArray("nodes"))))
            val action = step.optJSONObject("action") ?: continue
            if (action.optString("tool") == "done") break
            see(action.optString("tool"), JSONObject(action.toString()), JSONObject().put("ok", true))
        }
        return trail.route()
    }

    /** 题目里的精简表还原成工具返回的样子。 */
    private fun raw(nodes: JSONArray?): JSONArray = JSONArray().also { out ->
        for (i in 0 until (nodes?.length() ?: 0)) {
            val node = nodes!!.getJSONObject(i)
            val f = node.optString("f")
            out.put(JSONObject().put("index", node.optInt("i")).put("text", node.optString("t")).put("desc", node.optString("d"))
                .put("class", node.optString("c")).put("view_id", node.optString("id")).put("bounds", node.optString("b"))
                .put("clickable", 'c' in f).put("long_clickable", 'l' in f).put("scrollable", 's' in f).put("editable", 'e' in f)
                .put("password", 'p' in f).put("selected", 'x' in f).put("enabled", '-' !in f)
                .apply { if ('k' in f || 'u' in f) put("checked", 'k' in f) })
        }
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

    private companion object {
        // 防倒退：2026-12-22 的结果。每个任务最少 2 轮（给路线 + 核对），下限是 42 和 22。
        const val SECOND_SEEN = 48
        const val SECOND_HOLDOUT = 24
    }
}
