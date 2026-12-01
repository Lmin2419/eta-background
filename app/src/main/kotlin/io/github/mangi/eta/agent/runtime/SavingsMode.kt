package io.github.mangi.eta.agent.runtime

import android.content.Context
import kotlinx.serialization.Serializable

private const val MAX_RATE = 1_000_000.0
private const val MAX_PROMPT_LENGTH = 80
private const val TRAILING_PUNCTUATION = ".!?。！？,，;；~～"

private val DECIMAL_PATTERN = Regex("""^(?:[0-9]+(?:\.[0-9]+)?|\.[0-9]+)$""")
private val WHITESPACE_PATTERN = Regex("""\s+""")
private val ARITHMETIC_PATTERN =
    Regex("""^[0-9]{1,6}\s*[+\-*/×÷]\s*[0-9]{1,6}(?:\s*=\s*(?:[0-9]{1,7})?)?\s*$""")

private val GREETINGS_AND_THANKS = setOf(
    "hi",
    "hi there",
    "hello",
    "hello there",
    "hey",
    "yo",
    "howdy",
    "greetings",
    "good morning",
    "good afternoon",
    "good evening",
    "good night",
    "thanks",
    "thank you",
    "thank you very much",
    "thanks a lot",
    "thx",
    "ty",
    "cheers",
    "你好",
    "您好",
    "嗨",
    "哈啰",
    "哈囉",
    "哈罗",
    "大家好",
    "早上好",
    "早安",
    "午安",
    "晚上好",
    "晚安",
    "谢谢",
    "谢谢你",
    "谢谢您",
    "謝謝",
    "謝謝你",
    "謝謝您",
    "多谢",
    "多謝",
    "感谢",
    "感謝",
    "谢了",
    "謝了",
    "辛苦了"
)

private val DEFINITION_TERMS = listOf(
    "gravity",
    "重力",
    "光合作用",
    "kotlin",
    "android",
    "ai",
    "llm",
    "api"
)

private fun isValidRate(value: Double): Boolean =
    value.isFinite() && value >= 0.0 && value <= MAX_RATE

private fun parseRate(value: String): Double? {
    val text = value.trim()
    if (text.length !in 1..24 || !DECIMAL_PATTERN.matches(text)) return null
    val parsed = text.toDoubleOrNull() ?: return null
    return parsed.takeIf(::isValidRate)
}

private fun normalizePrompt(prompt: String): String? {
    if (prompt.length > MAX_PROMPT_LENGTH) return null
    if (prompt.any { it.isISOControl() || it == '\u2028' || it == '\u2029' }) return null

    var text = prompt.trim()
    if (text.isEmpty()) return null

    while (text.isNotEmpty() && text.last() in TRAILING_PUNCTUATION) {
        text = text.substring(0, text.length - 1).trimEnd()
    }

    if (text.isEmpty()) return null
    return WHITESPACE_PATTERN.replace(text.lowercase(), " ").trim()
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

internal object SavingsMode {
    private const val PREFS_NAME = "eta_savings"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_MODEL_ID = "model_id"
    private const val KEY_RATES_INPUT_PREFIX = "rates_input_"
    private const val KEY_RATES_OUTPUT_PREFIX = "rates_output_"

    fun enabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, value).apply()
    }

    fun modelId(context: Context): String =
        prefs(context).getString(KEY_MODEL_ID, "") ?: ""

    fun setModelId(context: Context, value: String) {
        prefs(context).edit().putString(KEY_MODEL_ID, value).apply()
    }

    fun rates(context: Context, modelId: String): SavingsRates? {
        val preferences = prefs(context)
        val inputKey = inputKey(modelId)
        val outputKey = outputKey(modelId)
        if (!preferences.contains(inputKey) || !preferences.contains(outputKey)) return null

        val rates = SavingsRates(
            input = Double.fromBits(preferences.getLong(inputKey, 0L)),
            output = Double.fromBits(preferences.getLong(outputKey, 0L))
        )
        return rates.takeIf { it.isValid() }
    }

    fun setRates(context: Context, modelId: String, value: SavingsRates?) {
        val editor = prefs(context).edit()
        require(value == null || value.isValid())
        if (value == null) {
            editor.remove(inputKey(modelId))
            editor.remove(outputKey(modelId))
        } else {
            editor.putLong(inputKey(modelId), value.input.toRawBits())
            editor.putLong(outputKey(modelId), value.output.toRawBits())
        }
        editor.apply()
    }

    fun eligible(prompt: String, freshOrdinaryChat: Boolean, hasContext: Boolean, attachments: Boolean, busy: Boolean): Boolean =
        freshOrdinaryChat && !hasContext && !attachments && !busy && matches(prompt)

    private fun matches(prompt: String): Boolean {
        val text = normalizePrompt(prompt) ?: return false
        if (text in GREETINGS_AND_THANKS) return true
        if (ARITHMETIC_PATTERN.matches(text)) return true
        return matchesSimpleDefinition(text)
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun inputKey(modelId: String): String = KEY_RATES_INPUT_PREFIX + modelId

    private fun outputKey(modelId: String): String = KEY_RATES_OUTPUT_PREFIX + modelId

    private fun matchesSimpleDefinition(text: String): Boolean {
        val compact = text.filterNot { it.isWhitespace() }

        for (term in DEFINITION_TERMS) {
            if (
                compact == "什么是$term" ||
                compact == "什麼是$term" ||
                compact == "${term}是什么" ||
                compact == "${term}是什麼" ||
                compact == "${term}是啥"
            ) {
                return true
            }

            if (
                text == "what is $term" ||
                text == "what's $term" ||
                text == "whats $term" ||
                text == "define $term" ||
                text == "definition of $term" ||
                text == "explain $term"
            ) {
                return true
            }
        }

        return false
    }
}
