package io.github.mangi.eta.agent.fastlane

import org.json.JSONObject
import java.io.Closeable
import java.io.File

/** 开发机上用的 [ScorerPicker]：打分走开发机版 libpxpllama（调用前已 System.load），每次挑选记一条明细。 */
internal class HostPicker private constructor(private val handle: Long) : FastPicker, Closeable {
    private val picker = ScorerPicker(FastScorer { prefix, rest, candidates ->
        val raw = LocalScorerNative.nativeScore(handle, prefix.toByteArray(Charsets.UTF_8), rest.toByteArray(Charsets.UTF_8),
            Array(candidates.size) { candidates[it].toByteArray(Charsets.UTF_8) }) ?: error("NO_RESULT")
        FastScores.parse(raw, candidates.size)
    })
    val log = mutableListOf<JSONObject>()

    override fun pick(target: String, candidates: List<FastPrompt.Candidate>): FastPicker.Picked? {
        val picked = picker.pick(target, candidates)
        picker.last?.let { trace ->
            log += JSONObject().put("target", trace.target).put("best", trace.best).put("confidence", trace.confidence.toDouble())
                .put("accepted", picked != null).put("ms", trace.ms.toDouble()).put("prompt_tokens", trace.tokens)
                .put("candidates", trace.lines.size)
        }
        return picked
    }

    override fun close() = LocalScorerNative.nativeFree(handle)

    companion object {
        fun open(model: File, threads: Int): HostPicker {
            val handle = LocalScorerNative.nativeLoad(model.absolutePath.toByteArray(Charsets.UTF_8),
                LocalScorer.CONTEXT_TOKENS, threads, LocalScorer.BRANCHES)
            check(handle != 0L) { "LOAD_FAILED ${model.name}" }
            return HostPicker(handle)
        }
    }
}
