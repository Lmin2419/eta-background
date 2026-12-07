package io.github.mangi.eta.agent.fastlane

import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.coroutineContext
import kotlin.math.exp
import kotlinx.coroutines.ensureActive

/**
 * 22 号方案第 0b 期「离线回放」：拿录下的步骤让本地小模型重选一遍，和大模型当时的选择比。
 * 两种条件：只给任务原话（偏悲观）；再加上大模型这一步的意图（偏乐观，接近第 1 期给小目标的情形）。
 * 报告只有数字，不带屏幕内容。
 */
internal class FastReplay(private val scorer: FastScorer) {

    data class Threshold(val confidence: Float, val handled: Int, val agreed: Int)

    data class Report(
        val model: String,
        val steps: Int,
        val covered: Int,
        val notCovered: Int,
        val notInTable: Int,
        val medianMs: Int,
        val p90Ms: Int,
        val medianPromptTokens: Int,
        val agreedTaskOnly: Int,
        val agreedWithIntent: Int,
        val thresholds: List<Threshold>,
        val finishedAt: Long,
    ) {
        fun percent(part: Int, whole: Int): Int = if (whole <= 0) 0 else (part * 100 + whole / 2) / whole

        fun toJson(): JSONObject = JSONObject()
            .put("v", 1).put("model", model).put("steps", steps).put("covered", covered)
            .put("not_covered", notCovered).put("not_in_table", notInTable)
            .put("median_ms", medianMs).put("p90_ms", p90Ms).put("median_prompt_tokens", medianPromptTokens)
            .put("agreed_task_only", agreedTaskOnly).put("agreed_with_intent", agreedWithIntent)
            .put("thresholds", JSONArray(thresholds.map {
                JSONObject().put("confidence", it.confidence.toDouble()).put("handled", it.handled).put("agreed", it.agreed)
            }))
            .put("finished_at", finishedAt)

        companion object {
            fun fromJson(json: JSONObject): Report = Report(
                model = json.optString("model"),
                steps = json.optInt("steps"),
                covered = json.optInt("covered"),
                notCovered = json.optInt("not_covered"),
                notInTable = json.optInt("not_in_table"),
                medianMs = json.optInt("median_ms"),
                p90Ms = json.optInt("p90_ms"),
                medianPromptTokens = json.optInt("median_prompt_tokens"),
                agreedTaskOnly = json.optInt("agreed_task_only"),
                agreedWithIntent = json.optInt("agreed_with_intent"),
                thresholds = json.optJSONArray("thresholds")?.let { array ->
                    (0 until array.length()).mapNotNull(array::optJSONObject).map {
                        Threshold(it.optDouble("confidence").toFloat(), it.optInt("handled"), it.optInt("agreed"))
                    }
                }.orEmpty(),
                finishedAt = json.optLong("finished_at"),
            )
        }
    }

    /** 一次选择：第一名、它在候选里的概率（把握）、是否和大模型一致。 */
    data class Choice(val label: String, val confidence: Float, val agreed: Boolean, val totalMs: Float, val promptTokens: Int)

    fun choose(step: JSONObject, condition: FastPrompt.Condition): Pair<FastPrompt.Built, Choice?> {
        val built = FastPrompt.build(step, condition)
        if (built.skip != null) return built to null
        val scores = scorer.score(FastPrompt.PREFIX, built.rest, built.labels)
        val probabilities = softmax(scores.logprob)
        val best = probabilities.indices.maxByOrNull { probabilities[it] } ?: return built to null
        val label = built.labels[best]
        return built to Choice(label, probabilities[best], label == built.expected, scores.totalMs, scores.promptTokens)
    }

    suspend fun run(
        steps: List<JSONObject>,
        model: String,
        now: () -> Long = System::currentTimeMillis,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Report {
        var covered = 0
        var notCovered = 0
        var notInTable = 0
        var agreedTaskOnly = 0
        var agreedWithIntent = 0
        val latencies = mutableListOf<Float>()
        val promptTokens = mutableListOf<Int>()
        val withIntent = mutableListOf<Choice>()
        steps.forEachIndexed { done, step ->
            coroutineContext.ensureActive()
            onProgress(done, steps.size)
            val (built, taskOnly) = choose(step, FastPrompt.Condition.TASK_ONLY)
            when (built.skip) {
                FastPrompt.Skip.NOT_COVERED -> notCovered++
                FastPrompt.Skip.NOT_IN_TABLE, FastPrompt.Skip.NO_NODES -> notInTable++
                null -> Unit
            }
            if (taskOnly == null) return@forEachIndexed
            coroutineContext.ensureActive()
            val (_, intent) = choose(step, FastPrompt.Condition.WITH_INTENT)
            covered++
            if (taskOnly.agreed) agreedTaskOnly++
            latencies += taskOnly.totalMs
            promptTokens += taskOnly.promptTokens
            if (intent != null) {
                if (intent.agreed) agreedWithIntent++
                latencies += intent.totalMs
                promptTokens += intent.promptTokens
                withIntent += intent
            }
        }
        onProgress(steps.size, steps.size)
        return Report(
            model = model,
            steps = steps.size,
            covered = covered,
            notCovered = notCovered,
            notInTable = notInTable,
            medianMs = percentile(latencies, 0.5f).toInt(),
            p90Ms = percentile(latencies, 0.9f).toInt(),
            medianPromptTokens = percentile(promptTokens.map(Int::toFloat), 0.5f).toInt(),
            agreedTaskOnly = agreedTaskOnly,
            agreedWithIntent = agreedWithIntent,
            thresholds = THRESHOLDS.map { confidence ->
                val handled = withIntent.filter { it.confidence >= confidence }
                Threshold(confidence, handled.size, handled.count(Choice::agreed))
            },
            finishedAt = now(),
        )
    }

    companion object {
        val THRESHOLDS = listOf(0.9f, 0.7f, 0.5f)

        /** 只在候选之间归一，得到「把握」。 */
        fun softmax(logprob: FloatArray): FloatArray {
            val max = logprob.filter { it.isFinite() }.maxOrNull() ?: return FloatArray(logprob.size)
            val weights = DoubleArray(logprob.size) { if (logprob[it].isFinite()) exp((logprob[it] - max).toDouble()) else 0.0 }
            val sum = weights.sum().takeIf { it > 0 } ?: return FloatArray(logprob.size)
            return FloatArray(logprob.size) { (weights[it] / sum).toFloat() }
        }

        /** 最近邻取分位数；空表为 0。 */
        fun percentile(values: List<Float>, fraction: Float): Float {
            if (values.isEmpty()) return 0f
            val sorted = values.sorted()
            val rank = kotlin.math.ceil(fraction * sorted.size).toInt().coerceIn(1, sorted.size)
            return sorted[rank - 1]
        }
    }
}
