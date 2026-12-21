package io.github.mangi.eta.agent.fastlane

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * 22 号方案：在开发机上用真模型跑离线回放（不用手机）。出题、打分、统计全用 App 里的 [FastPrompt]、[FastReplay]，
 * 只是打分库换成开发机版（scripts/build-llama-host.sh 编出来的 libpxpllama）。
 *
 * 默认跳过；要跑时设环境变量：
 * - PXP_BENCH_LIB：开发机版 libpxpllama.so 的路径；
 * - PXP_BENCH_MODELS：一个或多个 GGUF 路径，用 `:` 分开；
 * - PXP_BENCH_CASES：题目（默认 etax/llama/bench/cases.jsonl，由 make_cases.py 生成）；
 * - PXP_BENCH_OUT：结果 JSON（默认 build/fast-bench.json）；PXP_BENCH_THREADS：线程数（默认全部核心）。
 *
 * 结果里每个模型一份和手机上一样的回放报告，外加逐步明细：小模型选了什么、把握多少、标准答案排第几、
 * 是否落在「同样合理」的备选里（题目的 alt，宽松一致率）。
 */
@RunWith(RobolectricTestRunner::class)
class FastBenchTest {
    @Test fun replayCasesWithRealModels() {
        val lib = System.getenv("PXP_BENCH_LIB")
        val models = System.getenv("PXP_BENCH_MODELS")
        assumeTrue("PXP_BENCH_LIB / PXP_BENCH_MODELS not set", !lib.isNullOrBlank() && !models.isNullOrBlank())
        System.load(File(lib!!).absolutePath)
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "etax").isDirectory }
        val cases = File(System.getenv("PXP_BENCH_CASES") ?: File(root, "etax/llama/bench/cases.jsonl").path)
        val steps = cases.readLines().filter { it.isNotBlank() }.map(::JSONObject)
        val threads = System.getenv("PXP_BENCH_THREADS")?.toIntOrNull() ?: Runtime.getRuntime().availableProcessors()
        val out = JSONObject().put("cases", cases.name).put("steps", steps.size).put("threads", threads)
        val results = JSONArray()
        for (path in models!!.split(':').filter { it.isNotBlank() }) {
            results.put(benchOne(File(path), steps, threads))
        }
        out.put("models", results)
        val target = File(System.getenv("PXP_BENCH_OUT") ?: "build/fast-bench.json")
        target.absoluteFile.parentFile?.mkdirs()
        target.writeText(out.toString(1))
    }

    private fun benchOne(model: File, steps: List<JSONObject>, threads: Int): JSONObject {
        val handle = LocalScorerNative.nativeLoad(model.absolutePath.toByteArray(Charsets.UTF_8),
            LocalScorer.CONTEXT_TOKENS, threads, LocalScorer.BRANCHES)
        check(handle != 0L) { "LOAD_FAILED ${model.name}" }
        try {
            // 逐步明细和统计报告用同一份打分：同一道题只算一次。
            val cache = HashMap<String, FastScores>()
            val scorer = FastScorer { prefix, rest, candidates ->
                cache.getOrPut(prefix + '\u0000' + rest + '\u0000' + candidates.joinToString(",")) {
                    val raw = LocalScorerNative.nativeScore(handle, prefix.toByteArray(Charsets.UTF_8), rest.toByteArray(Charsets.UTF_8),
                        Array(candidates.size) { candidates[it].toByteArray(Charsets.UTF_8) }) ?: error("NO_RESULT")
                    FastScores.parse(raw, candidates.size)
                }
            }
            val replay = FastReplay(scorer)
            val details = JSONArray()
            steps.forEachIndexed { number, step ->
                val row = JSONObject().put("n", number).put("kind", step.optString("kind")).put("task", step.optString("task"))
                for (condition in FastPrompt.Condition.entries) {
                    val (built, choice) = replay.choose(step, condition)
                    if (built.skip != null) { row.put("skip", built.skip.name); break }
                    choice ?: continue
                    val alternatives = altLabels(step, condition)
                    row.put("expected", built.expected).put("expected_line", line(built, built.expected))
                    if (condition == FastPrompt.Condition.WITH_INTENT) {
                        // 不用模型的对照：意图里最后提到的候选名字。
                        val match = FastPrompt.textMatch(built)
                        row.put("match", match ?: JSONObject.NULL).put("match_ok", match != null && match == built.expected)
                    }
                    row.put(condition.name.lowercase(), JSONObject()
                        .put("label", choice.label).put("line", line(built, choice.label))
                        .put("confidence", choice.confidence.toDouble())
                        .put("agreed", choice.agreed)
                        .put("lenient", choice.agreed || choice.label in alternatives)
                        .put("expected_rank", choice.expectedRank)
                        .put("ms", choice.totalMs.toDouble())
                        .put("prompt_tokens", choice.promptTokens))
                }
                details.put(row)
            }
            val report = runBlocking { replay.run(steps, model.name) }
            return JSONObject()
                .put("model", model.name)
                .put("describe", LocalScorerNative.nativeDescribe(handle))
                .put("report", report.toJson())
                .put("details", details)
        } finally {
            LocalScorerNative.nativeFree(handle)
        }
    }

    /** 题目里「同样合理」的备选动作，换成这一张表里的编号。 */
    private fun altLabels(step: JSONObject, condition: FastPrompt.Condition): Set<String> {
        val alt = step.optJSONArray("alt") ?: return emptySet()
        return (0 until alt.length()).mapNotNull { k ->
            val copy = JSONObject(step.toString()).put("action", alt.getJSONObject(k))
            FastPrompt.build(copy, condition).expected
        }.toSet()
    }

    private fun line(built: FastPrompt.Built, label: String?): String =
        label?.let { wanted -> built.rest.lineSequence().firstOrNull { it.startsWith("$wanted ") } }.orEmpty()
}
