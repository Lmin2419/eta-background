package io.github.mangi.eta.ui

import android.app.Application
import io.github.mangi.eta.R
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LayoutCopy38Test {
    @Test @Config(qualifiers = "zh-rCN") fun simplified() = brief(23)
    @Test @Config(qualifiers = "zh-rTW") fun traditional() = brief(23)
    @Test @Config(qualifiers = "en-rUS") fun english() = brief(56)
    private fun brief(limit: Int) {
        val app = RuntimeEnvironment.getApplication()
        val labels = listOf(
            R.string.layout_memory_off, R.string.layout_memory_per_turn, R.string.layout_usage_note,
            R.string.layout_skills_choose_package, R.string.layout_appearance_turn_stats_summary,
            R.string.layout_appearance_fold_process_summary, R.string.layout_scheduled_intro,
            R.string.layout_common_tasks_description, R.string.layout_model_presets_summary,
            R.string.layout_web_tools_overview_remote_note,
        ).map { app.getString(it) } + app.getString(R.string.layout_memory_budget_summary, "32,000")
        for (text in labels) {
            assertTrue(text, text.length in 1..limit && '\n' !in text)
            assertTrue(text, listOf("注入", "上下文", "協定", "协议").none(text::contains))
        }
    }
}
