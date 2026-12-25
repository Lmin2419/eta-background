package io.github.mangi.eta.agent.operate

import org.json.JSONObject

/** Local duration-only instrumentation. It never participates in a screen decision. */
internal enum class ScreenPhase(val key: String) {
    OBSERVE("observe"),
    MODEL("model"),
    ACTION("action"),
    WAIT("wait"),
    RECHECK("recheck"),
}

/**
 * The outer tool call can include an internal settle/read; without a reported split
 * it is measured as one action. Do not infer internal wait time from a result code.
 */
internal class ScreenPhaseTiming(private val nanoTime: () -> Long = System::nanoTime) {
    private val task = LongArray(ScreenPhase.entries.size)
    private val step = LongArray(ScreenPhase.entries.size)
    private var measured = false
    private var stepMeasured = false

    fun <T> measure(phase: ScreenPhase, block: () -> T): T {
        val start = nanoTime()
        try {
            return block()
        } finally {
            val elapsed = (nanoTime() - start).coerceAtLeast(0)
            task[phase.ordinal] += elapsed
            step[phase.ordinal] += elapsed
            measured = true
            stepMeasured = true
        }
    }

    /** Pending measurements belong to the next recorded result, not a fabricated extra step. */
    fun takeStep(): JSONObject? {
        if (!stepMeasured) return null
        val result = project(step)
        step.fill(0)
        stepMeasured = false
        return result
    }

    fun total(): JSONObject? = if (measured) project(task) else null

    private fun project(values: LongArray): JSONObject = JSONObject().apply {
        for (phase in ScreenPhase.entries) put(phase.key, values[phase.ordinal] / 1_000_000L)
    }

    companion object {
        /** Archive exports only the new field's fixed numeric duration keys. */
        fun safeProjection(source: JSONObject): JSONObject = JSONObject().apply {
            for (phase in ScreenPhase.entries) {
                val value = source.opt(phase.key)
                if (value is Number) put(phase.key, value.toLong().coerceAtLeast(0))
            }
        }
    }
}
