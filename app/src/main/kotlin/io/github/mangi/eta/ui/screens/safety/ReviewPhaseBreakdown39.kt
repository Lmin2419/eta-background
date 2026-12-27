package io.github.mangi.eta.ui.screens.safety

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.theme.EtaTheme
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Text

internal object ReviewPhases39 {
    private const val MAX_MS = 86_400_000L
    private val keys = listOf("observe", "model", "action", "wait", "recheck")
    fun duration(value: Any?): Long? = when (value) {
        is Int -> value.toLong()
        is Long -> value
        else -> null
    }?.takeIf { it in 0..MAX_MS }
    fun parse(value: JSONObject): List<Long>? {
        val times = keys.map { duration(value.opt(it)) ?: return null }
        return times.takeIf { it.sum() <= MAX_MS }
    }
}

/** Read-only, measured milliseconds. Old records and malformed phase data stay unchanged. */
@Composable
internal fun ReviewPhaseBreakdown39(phases: JSONObject, elapsed: Any?) {
    val durations = remember(phases) { ReviewPhases39.parse(phases) } ?: return
    val total = durations.sum()
    val colors = EtaTheme.colors
    val segmentColors = listOf(colors.outlineStrong, colors.textTertiary, colors.textPrimary,
        colors.accent, colors.textSecondary)
    val labels = listOf(R.string.step_review_observe, R.string.step_review_model, R.string.step_review_action,
        R.string.step_review_wait, R.string.step_review_recheck)
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.step_review_phase_title), style = EtaTheme.type.rowTitle, color = colors.textPrimary)
        ReviewPhases39.duration(elapsed)?.let {
            Text(stringResource(R.string.step_review_elapsed, it), style = EtaTheme.type.footnote, color = colors.textSecondary)
        }
        if (total > 0) Canvas(Modifier.fillMaxWidth().height(6.dp)) {
            var left = 0f
            durations.forEachIndexed { index, value ->
                val width = (size.width * (value.toDouble() / total).toFloat()).coerceAtMost((size.width - left).coerceAtLeast(0f))
                if (width > 0f) drawRect(segmentColors[index], Offset(left, 0f), Size(width, size.height))
                left += width
            }
        }
        durations.forEachIndexed { i, value ->
            Text(stringResource(R.string.step_review_phase_value, stringResource(labels[i]), value),
                color = colors.textPrimary, style = EtaTheme.type.footnote)
        }
        Text(stringResource(R.string.step_review_action_note), color = colors.textSecondary, style = EtaTheme.type.footnote)
    }
}
