package io.github.mangi.eta.agent.fastlane

import org.json.JSONArray
import org.json.JSONObject

/**
 * 22 号方案第 1a 期：在开发机上模拟「大模型给路线、快手层按名字逐屏执行」。
 *
 * 一个任务是一串屏幕（题目里同一任务的各步），每屏有标准答案。快手层的动作和标准答案一样，就换到下一屏；
 * 交回时算大模型一轮：它看着当前屏幕做这一步，再给出后面的路线（用题目里和标准答案一步对一步的 exact 路线）；
 * 点错算大模型两轮（发现点错、退回），之后同交回。不在标准答案里的往下滑不换屏，只记一次多滑。
 * 每步都问大模型的现状记 n + 1 轮（n 步动作加最后核对一轮），快手层记 1（给路线）+ 交回 + 点错×2 + 1（核对）。
 */
internal class FastLaneSim(private val lane: FastLane) {
    data class Result(
        val task: String,
        val holdout: Boolean,
        val actions: Int,
        val baselineRounds: Int,
        val laneRounds: Int,
        val localActions: Int,
        val skips: Int,
        val handBacks: List<String>,
        val wrong: List<String>,
        val extraScrolls: Int,
        val decideMs: List<Double>,
        val modelCalls: Int,
        val modelMs: Double,
        val log: List<String>,
    ) {
        fun toJson(): JSONObject = JSONObject()
            .put("task", task).put("holdout", holdout).put("actions", actions)
            .put("baseline_rounds", baselineRounds).put("lane_rounds", laneRounds)
            .put("local_actions", localActions).put("skips", skips)
            .put("hand_backs", JSONArray(handBacks)).put("wrong", JSONArray(wrong))
            .put("extra_scrolls", extraScrolls).put("model_calls", modelCalls).put("model_ms", modelMs)
            .put("log", JSONArray(log))
    }

    private class Gold(val step: JSONObject) {
        val nodes: JSONArray? = step.optJSONArray("nodes")
        val action: JSONObject = step.optJSONObject("action") ?: JSONObject()
        val tool: String = action.optString("tool")
        val offsetOf: Map<Int, Int> = FastPrompt.candidates(nodes).second
        val candidates = FastPrompt.candidates(nodes).first

        /** 点的是不是标准答案（或同样合理的备选）那一行。 */
        fun tapMatches(offset: Int): Boolean {
            val indices = buildList {
                if (tool == "tap_element") add(action.optInt("index", -1))
                step.optJSONArray("alt")?.let { alt ->
                    for (k in 0 until alt.length()) alt.optJSONObject(k)?.takeIf { it.optString("tool") == "tap_element" }
                        ?.let { add(it.optInt("index", -1)) }
                }
            }
            return indices.any { offsetOf[it] == offset }
        }

        fun targetLine(): String = when (tool) {
            "tap_element" -> offsetOf[action.optInt("index", -1)]?.let { o -> candidates.firstOrNull { it.offset == o }?.line } ?: "?"
            "scroll" -> "往下滑"
            "press_key" -> "返回"
            "type_text" -> "输入"
            else -> tool
        }
    }

    fun run(task: String, steps: List<JSONObject>, blind: List<FastRoute.Step>, exact: JSONArray, holdout: Boolean): Result {
        val all = steps.map(::Gold)
        val golds = all.filter { it.tool != "done" }
        val final = all.lastOrNull()?.takeIf { it.tool == "done" }
        require(exact.length() == golds.size) { "$task: exact 路线 ${exact.length()} 步，标准答案 ${golds.size} 步" }

        fun planFrom(k: Int): List<FastRoute.Step> = buildList {
            for (j in k until exact.length()) {
                val e = exact.getJSONObject(j)
                if (e.has("find")) continue
                if (e.has("swipe")) break
                add(requireNotNull(FastRoute.parseStep(e)) { "$task: 看不懂 $e" })
            }
        }

        var k = 0
        var route = blind
        var r = 0
        var scrolled = 0
        var rounds = 1
        var local = 0
        var skips = 0
        var extraScrolls = 0
        var modelCalls = 0
        var modelMs = 0.0
        val handBacks = mutableListOf<String>()
        val wrong = mutableListOf<String>()
        val decideMs = mutableListOf<Double>()
        val log = mutableListOf<String>()

        fun replan(next: Int) {
            k = next
            route = planFrom(k)
            r = 0
            scrolled = 0
        }

        while (k < golds.size) {
            val gold = golds[k]
            if (r >= route.size) {
                rounds++
                handBacks += "ROUTE_END"
                log += "#$k 路线走完 → 交回（大模型：${gold.targetLine()}）"
                replan(k + 1)
                continue
            }
            val step = route[r]
            val started = System.nanoTime()
            val decision = lane.decide(gold.nodes, step as FastRoute.Step.OnScreen, scrolled)
            decideMs += (System.nanoTime() - started) / 1e6
            when (decision) {
                is FastLane.Decision.Tap -> {
                    if (decision.how == FastLane.How.MODEL) { modelCalls++; modelMs += decision.modelMs }
                    if (gold.tool == "tap_element" && gold.tapMatches(decision.target.offset)) {
                        log += "#$k $step → 点「${decision.target.line}」(${decision.how}) ✓"
                        local++; k++; r++; scrolled = 0
                    } else {
                        log += "#$k $step → 点「${decision.target.line}」(${decision.how}) ✗ 应为「${gold.targetLine()}」"
                        wrong += "$task #$k ${decision.how}: 点了「${decision.target.line}」应为「${gold.targetLine()}」"
                        rounds += 2
                        replan(k + 1)
                    }
                }
                is FastLane.Decision.Type -> {
                    val next = golds.getOrNull(k + 1)
                    when {
                        gold.tool == "type_text" -> { log += "#$k $step → 输入 ✓"; local++; k++; r++ }
                        gold.tool == "tap_element" && gold.tapMatches(decision.target.offset) && next?.tool == "type_text" -> {
                            log += "#$k $step → 直接写进「${decision.target.line}」✓（省掉先点输入框）"
                            local++; k += 2; r++
                        }
                        else -> {
                            log += "#$k $step → 输入 ✗ 应为「${gold.targetLine()}」"
                            wrong += "$task #$k: 输入了，应为「${gold.targetLine()}」"
                            rounds += 2
                            replan(k + 1)
                        }
                    }
                }
                FastLane.Decision.Back -> {
                    if (gold.tool == "press_key") { log += "#$k 返回 ✓"; local++; k++; r++ }
                    else {
                        log += "#$k 返回 ✗ 应为「${gold.targetLine()}」"
                        wrong += "$task #$k: 返回了，应为「${gold.targetLine()}」"
                        rounds += 2
                        replan(k + 1)
                    }
                }
                FastLane.Decision.ScrollDown -> {
                    scrolled++
                    if (gold.tool == "scroll" && gold.action.optString("direction") == "down") {
                        log += "#$k $step 不在屏上 → 往下滑 ✓"; local++; k++
                    } else {
                        log += "#$k $step 不在屏上 → 往下滑（多余，应为「${gold.targetLine()}」）"; extraScrolls++
                    }
                }
                is FastLane.Decision.Skip -> {
                    if (gold.tool == "tap_element" && gold.tapMatches(decision.target.offset)) {
                        log += "#$k $step → 以为已是这个状态，没动 ✗"
                        wrong += "$task #$k: 没拨「${decision.target.line}」"
                        rounds += 2
                        replan(k + 1)
                    } else {
                        log += "#$k $step → 已是这个状态，跳过"; skips++; r++
                    }
                }
                is FastLane.Decision.HandBack -> {
                    rounds++
                    handBacks += decision.reason.name
                    log += "#$k $step → 交回 ${decision.reason}（${decision.detail.take(60)}）；大模型：${gold.targetLine()}"
                    replan(k + 1)
                }
            }
        }
        // 最后一屏：路线里还剩的步只该是「已经是这个状态」或者交回。
        if (final != null) {
            while (r < route.size) {
                val step = route[r]
                when (val decision = lane.decide(final.nodes, step as FastRoute.Step.OnScreen, 0)) {
                    is FastLane.Decision.Skip -> { log += "终屏 $step → 已是这个状态，跳过"; skips++; r++ }
                    is FastLane.Decision.HandBack -> { log += "终屏 $step → 交回 ${decision.reason}"; break }
                    else -> {
                        log += "终屏 $step → $decision ✗ 任务已经做完还在动"
                        wrong += "$task 终屏: 多做了 $step"
                        rounds += 2
                        break
                    }
                }
            }
        }
        rounds++ // 最后大模型核对一轮
        return Result(task, holdout, golds.size, golds.size + 1, rounds, local, skips, handBacks, wrong, extraScrolls,
            decideMs, modelCalls, modelMs, log)
    }
}
