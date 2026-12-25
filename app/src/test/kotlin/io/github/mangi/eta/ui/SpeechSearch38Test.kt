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
class SpeechSearch38Test {
    @Test @Config(qualifiers = "zh-rCN")
    fun simplified() = checkWords("连续对话", "继续听", "自动接着听", "听写")

    @Test @Config(qualifiers = "zh-rTW")
    fun traditional() = checkWords("連續對話", "繼續聽", "自動接著聽", "聽寫")

    @Test @Config(qualifiers = "en-rUS")
    fun english() = checkWords("Continuous conversation", "keep listening", "listen again", "dictation")

    private fun checkWords(vararg words: String) {
        val app = RuntimeEnvironment.getApplication()
        val groups = SettingsCategory.entries.map { category ->
            SettingsGroup(category.name, category.title, category.sections.flatMap { it.rows.toList() }.associateWith { {} })
        }
        for (word in words) {
            val hits = groups.matchingSettings(word, app::getString)
            assertTrue(word, hits.any { R.string.speech_settings_title in it.rows })
        }
    }
}
