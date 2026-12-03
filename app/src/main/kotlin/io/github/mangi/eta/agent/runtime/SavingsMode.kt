package io.github.mangi.eta.agent.runtime

import kotlinx.serialization.Serializable

/*
 * 省钱模式 2026120301 起下线（用户决定）：不再有开关、不再分流到别的模型。
 * 这两个类型还留着，因为运行请求、运行记录和已保存的回复里带着它们，旧的省钱回复要能照常读出、显示。
 */

private const val MAX_RATE = 1_000_000.0
private val DECIMAL_PATTERN = Regex("""^(?:[0-9]+(?:\.[0-9]+)?|\.[0-9]+)$""")

private fun isValidRate(value: Double): Boolean =
    value.isFinite() && value >= 0.0 && value <= MAX_RATE

private fun parseRate(value: String): Double? {
    val text = value.trim()
    if (text.length !in 1..24 || !DECIMAL_PATTERN.matches(text)) return null
    val parsed = text.toDoubleOrNull() ?: return null
    return parsed.takeIf(::isValidRate)
}

@Serializable
internal data class SavingsRates(val input: Double, val output: Double) {
    fun isValid(): Boolean = isValidRate(input) && isValidRate(output)

    companion object {
        fun parse(input: String, output: String): SavingsRates? {
            val parsedInput = parseRate(input) ?: return null
            val parsedOutput = parseRate(output) ?: return null
            return SavingsRates(parsedInput, parsedOutput)
        }
    }
}

@Serializable
internal data class SavingsTurn(
    val defaultModelId: String,
    val modelName: String,
    val normalRates: SavingsRates? = null,
    val economyRates: SavingsRates? = null
) {
    fun estimate(inputTokens: Long?, outputTokens: Long?): Double? {
        if (inputTokens == null || outputTokens == null) return null
        if (inputTokens < 0L || outputTokens < 0L) return null

        val normal = normalRates ?: return null
        val economy = economyRates ?: return null
        if (!normal.isValid() || !economy.isValid()) return null

        val inputDelta = normal.input - economy.input
        val outputDelta = normal.output - economy.output
        return (
            inputDelta * inputTokens.toDouble() +
                outputDelta * outputTokens.toDouble()
            ) / 1_000_000.0
    }
}
