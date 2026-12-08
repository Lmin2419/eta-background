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
 *
 * 第 0c 期加三项：大模型选的在不在小模型前三名里；不用模型、拿意图里的词对元素名字能对上多少（对照）；
 * 有多少步真的带了意图文字、带了元素位置（决定上面两种条件、并行有没有生效）。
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
        /** 能交给小模型的步里：带了意图文字的、带了元素位置的。 */
        val withIntentText: Int = 0,
        val withPositions: Int = 0,
        /** 有意图时，大模型选的在小模型前三名里的步数。 */
        val top3WithIntent: Int = 0,
        /** 不用模型的对照：对上了某个名字的步数、其中和大模型一样的步数。 */
        val matchPicked: Int = 0,
        val matchAgreed: Int = 0,
        /** 1 = 第 0b 期的报告，没有上面五项。 */
        val version: Int = FastReplay.VERSION,
    ) {
        fun percent(part: Int, whole: Int): Int = if (whole <= 0) 0 else (part * 100 + whole / 2) / whole

        fun toJson(): JSONObject = JSONObject()
            .put("v", version).put("model", model).put("steps", steps).put("covered", covered)
            .put("not_covered", notCovered).put("not_in_table", notInTable)
            .put("median_ms", medianMs).put("p90_ms", p90Ms).put("median_prompt_tokens", medianPromptTokens)
            .put("agreed_task_only", agreedTaskOnly).put("agreed_with_intent", agreedWithIntent)
            .put("thresholds", JSONArray(thresholds.map {
                JSONObject().put("confidence", it.confidence.toDouble()).put("handled", it.handled).put("agreed", it.agreed)
            }))
            .put("finished_at", finishedAt)
            .put("with_intent_text", withIntentText).put("with_positions", withPositions)
            .put("top3_with_intent", top3WithIntent).put("match_picked", matchPicked).put("match_agreed", matchAgreed)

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
                withIntentText = json.optInt("with_intent_text"),
                withPositions = json.optInt("with_positions"),
                top3WithIntent = json.optInt("top3_with_intent"),
                matchPicked = json.optInt("match_picked"),
                matchAgreed = json.optInt("match_agreed"),
                version = json.optInt("v", 1),
            )
        }
    }

    /** 一次选择：第一名、它在候选里的概率（把握）、是否和大模型一致、大模型选的排第几（没有为 0）。 */
    data class Choice(val label: String, val confidence: Float, val agreed: Boolean, val totalMs: Float, val promptTokens: Int,
                      val expectedRank: Int = 0)

    fun choose(step: JSONObject, condition: FastPrompt.Condition): Pair<FastPrompt.Built, Choice?> {
        val built = FastPrompt.build(step, condition)
        if (built.skip != null) return built to null
        val scores = scorer.score(FastPrompt.PREFIX, built.rest, built.labels)
        val probabilities = softmax(scores.logprob)
        val best = probabilities.indices.maxByOrNull { probabilities[it] } ?: return built to null
        val label = built.labels[best]
        val expectedAt = built.expected?.let { built.labels.indexOf(it) } ?: -1
        val rank = if (expectedAt < 0) 0 else 1 + probabilities.indices.count { probabilities[it] > probabilities[expectedAt] }
        return built to Choice(label, probabilities[best], label == built.expected, scores.totalMs, scores.promptTokens, rank)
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
        var withIntentText = 0
        var withPositions = 0
        var top3 = 0
        var matchPicked = 0
        var matchAgreed = 0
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
            val (intentBuilt, intent) = choose(step, FastPrompt.Condition.WITH_INTENT)
            covered++
            if (intentBuilt.intent.isNotEmpty()) withIntentText++
            if (intentBuilt.positioned) withPositions++
            FastPrompt.textMatch(intentBuilt)?.let { picked ->
                matchPicked++
                if (picked == intentBuilt.expected) matchAgreed++
            }
            if (taskOnly.agreed) agreedTaskOnly++
            latencies += taskOnly.totalMs
            promptTokens += taskOnly.promptTokens
            if (intent != null) {
                if (intent.agreed) agreedWithIntent++
                if (intent.expectedRank in 1..3) top3++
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
            withIntentText = withIntentText,
            withPositions = withPositions,
            top3WithIntent = top3,
            matchPicked = matchPicked,
            matchAgreed = matchAgreed,
        )
    }

    companion object {
        val THRESHOLDS = listOf(0.9f, 0.7f, 0.5f)
        const val VERSION = 2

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
