package io.github.mangi.eta.agent.fastlane

import android.os.Build
import java.io.Closeable
import java.io.File

/** 22 号方案第 0b 期：本地小模型做选择题——给提示和候选，返回每个候选的对数概率。 */
internal fun interface FastScorer {
    fun score(prefix: String, rest: String, candidates: List<String>): FastScores
}

internal data class FastScores(
    val logprob: FloatArray,
    val tokens: IntArray,
    val promptTokens: Int,
    val reusedTokens: Int,
    val branchTokens: Int,
    val branches: Int,
    val prefillMs: Float,
    val branchMs: Float,
    val totalMs: Float,
) {
    companion object {
        /** 原生层返回的扁平数组：各候选对数概率、各候选 token 数、再接 7 个统计值。 */
        fun parse(raw: FloatArray, count: Int): FastScores {
            require(raw.size == count * 2 + 7) { "unexpected score layout" }
            val stats = count * 2
            return FastScores(
                logprob = raw.copyOfRange(0, count),
                tokens = IntArray(count) { raw[count + it].toInt() },
                promptTokens = raw[stats].toInt(),
                reusedTokens = raw[stats + 1].toInt(),
                branchTokens = raw[stats + 2].toInt(),
                branches = raw[stats + 3].toInt(),
                prefillMs = raw[stats + 4],
                branchMs = raw[stats + 5],
                totalMs = raw[stats + 6],
            )
        }
    }
}

/** JNI 入口（libpxpllama.so，只有 arm64-v8a）。文字一律转 UTF-8 字节传进去。 */
internal object LocalScorerNative {
    val available: Boolean by lazy {
        Build.SUPPORTED_64_BIT_ABIS.contains("arm64-v8a") && runCatching { System.loadLibrary("pxpllama") }.isSuccess
    }

    @JvmStatic external fun nativeLoad(path: ByteArray, nCtx: Int, nThreads: Int, nBranches: Int): Long
    @JvmStatic external fun nativeFree(handle: Long)
    @JvmStatic external fun nativeDescribe(handle: Long): String
    @JvmStatic external fun nativeCountTokens(handle: Long, text: ByteArray): Int
    @JvmStatic external fun nativeScore(handle: Long, prefix: ByteArray, rest: ByteArray, candidates: Array<ByteArray>): FloatArray?
}

/** 一个加载好的模型；同一时间只跑一个打分。用完必须 [close]。 */
internal class LocalScorer private constructor(private var handle: Long) : FastScorer, Closeable {
    val description: String = LocalScorerNative.nativeDescribe(handle)

    @Synchronized
    override fun score(prefix: String, rest: String, candidates: List<String>): FastScores {
        check(handle != 0L) { "CLOSED" }
        val raw = LocalScorerNative.nativeScore(
            handle,
            prefix.toByteArray(Charsets.UTF_8),
            rest.toByteArray(Charsets.UTF_8),
            Array(candidates.size) { candidates[it].toByteArray(Charsets.UTF_8) },
        ) ?: error("NO_RESULT")
        return FastScores.parse(raw, candidates.size)
    }

    @Synchronized
    override fun close() {
        if (handle != 0L) LocalScorerNative.nativeFree(handle)
        handle = 0L
    }

    companion object {
        const val CONTEXT_TOKENS = 4096
        /** 分支只有「第一位数字」那几条（0–9），一批就能算完。 */
        const val BRANCHES = 10

        /** 加载失败抛 [IllegalStateException]，消息是固定错误码。 */
        fun open(model: File, threads: Int = performanceCores()): LocalScorer {
            check(LocalScorerNative.available) { "UNSUPPORTED_DEVICE" }
            val handle = LocalScorerNative.nativeLoad(model.absolutePath.toByteArray(Charsets.UTF_8), CONTEXT_TOKENS, threads, BRANCHES)
            check(handle != 0L) { "LOAD_FAILED" }
            return LocalScorer(handle)
        }

        /** 大核数：最高频率达到最快核 70% 的核心，限制在 2–6；读不到按 4。 */
        fun performanceCores(): Int {
            val frequencies = (0 until Runtime.getRuntime().availableProcessors()).mapNotNull { cpu ->
                runCatching { File("/sys/devices/system/cpu/cpu$cpu/cpufreq/cpuinfo_max_freq").readText().trim().toLong() }.getOrNull()
            }
            val fastest = frequencies.maxOrNull() ?: return 4
            return frequencies.count { it >= fastest * 7 / 10 }.coerceIn(2, 6)
        }
    }
}
