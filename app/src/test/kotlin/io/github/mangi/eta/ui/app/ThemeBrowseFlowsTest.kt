package io.github.mangi.eta.ui.app

import io.github.mangi.eta.ui.components.assertSystemText
import android.app.Application
import android.view.PixelCopy
import androidx.compose.foundation.clickable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import io.github.mangi.eta.ui.model.AgentChatUiState
import io.github.mangi.eta.ui.model.AgentModelPickerUiState
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.screens.home.AgentHomeScreen
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.model.AppearanceThemeMode
import io.github.mangi.eta.data.model.AppearanceThemePreset
import io.github.mangi.eta.ui.app.hub.ChatHubActions
import io.github.mangi.eta.ui.app.hub.ChatHubTab
import io.github.mangi.eta.ui.app.hub.HubBadges
import io.github.mangi.eta.ui.app.hub.HubTab
import io.github.mangi.eta.ui.app.hub.MainHub
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.model.ConversationModeUi
import io.github.mangi.eta.ui.model.ConversationPaneUiState
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.yukonga.miuix.kmp.basic.Text

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThemeBrowseFlowsTest {
    @Before fun setup() = DeviceModeScreens.initEnvironment()

    private val today = LocalDate.now()
    private val past = today.minusYears(2)
    private fun millis(day: LocalDate) = day.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val pinned = ConversationSummaryUi("pin", "周末徒步", "周六在东门集合。", "12:00", millis(today),
        ConversationModeUi.Chat, isPinned = true)
    private val running = pinned.copy(id = "run", title = "旅行预算", preview = "正在整理车票和住宿费用。", isActiveRun = true,
        isPinned = false, updatedAtMillis = millis(today.minusDays(1)))
    private val old = pinned.copy(id = "old", title = "上次的读书笔记", preview = "第二章讨论了城市的公共空间。", isPinned = false,
        updatedAtMillis = millis(past))
    private val rows = listOf(old, running, pinned, pinned.copy(id = "archived", title = "已归档样本", archivedAt = millis(today)))
    private fun label(id: Int) = RuntimeEnvironment.getApplication().getString(id)
    private fun Stage3TestPanel.labels() = nodes().flatMap { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
            node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
    }

    private fun Stage3TestPanel.tap(label: String) {
        val node = nodes().firstOrNull { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } ||
                label in node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        } ?: error("Missing $label in " + labels())
        click(node)
        advance(8)
    }

    private fun Stage3TestPanel.edit(text: String) {
        val action = nodes().mapNotNull { it.config.getOrNull(SemanticsActions.SetText)?.action }.single()
        assertTrue(action(AnnotatedString(text)))
        advance(8)
    }

    private fun Stage3TestPanel.input() = nodes().single { it.config.getOrNull(SemanticsActions.SetText) != null }
        .config[SemanticsProperties.EditableText].text

    private fun capture(preset: AppearanceThemePreset, suffix: String = "light", dark: Boolean = false, scale: Float = 1f,
        act: Stage3TestPanel.() -> Unit) {
        val selected = mutableStateOf<String?>(null)
        val query = mutableStateOf("")
        val actions = ChatHubActions({}, {}, {}, { query.value = it }, { selected.value = it }, {}, {}, {}, {}, {}, {}, {}, {}, {},
            onSendPrompt = { error("Unexpected draft submission") })
        val shot = DeviceModeScreens.capture("browse-" + preset.key + "-" + suffix, dark, scale, deviceMode = false,
            act = { it.act() }) {
            AgentAppTheme(AppearanceSettings(themePreset = preset, blurEnabled = false,
                themeMode = if (dark) AppearanceThemeMode.DARK else AppearanceThemeMode.LIGHT),
                applyInterfaceScale = false, couiOverlayHost = false) {
                val holder = rememberSaveableStateHolder()
                val id = selected.value
                if (id == null) holder.SaveableStateProvider("hub") {
                    // A result from the persisted message index may match neither title nor preview.
                    val matches = if (query.value == "建筑") listOf(old) else rows.filter {
                        it.title.contains(query.value) || it.preview.contains(query.value)
                    }
                    MainHub(HubTab.Chat, {}, HubBadges()) {
                        ChatHubTab(ConversationPaneUiState(matches, null, query.value), null, actions)
                    }
                } else Text("返回 · " + id, Modifier.clickable { selected.value = null })
            }
        }
        assertEquals(PixelCopy.SUCCESS, shot.result)
        assertTrue("Blank " + preset.key, shot.ink > 180)
    }

    @Test fun classicAndJournalReturnToTheRightConversationAndChapter() {
        val first = AgentChatUiState(messages = listOf(UserMessageUi("u1", "第一章的约定"), AgentMessageUi("a1", "约定周五见面。"),
            UserMessageUi("u2", "第二章的手记"), AgentMessageUi("a2", "已经整理完成。")), input = "", isStreaming = false, thinkingEnabled = false)
        val second = first.copy(messages = listOf(UserMessageUi("u3", "另一份行程"), AgentMessageUi("a3", "明天出发。")))
        for (preset in listOf(AppearanceThemePreset.CLASSIC, AppearanceThemePreset.MULBERRY)) {
            val original = androidx.compose.runtime.mutableStateOf(true)
            val shot = DeviceModeScreens.capture("maintenance-conversation-" + preset.key, deviceMode = false, act = { panel ->
                if (preset == AppearanceThemePreset.MULBERRY) {
                    panel.tap(label(R.string.journal_prev_chapter))
                    assertFalse("第二章的手记" in panel.labels())
                    val position = RuntimeEnvironment.getApplication().getString(R.string.journal_chapter_position, 1, 2)
                    panel.assertSystemText(position)
                    panel.assertSystemText("第一章的约定")
                    panel.tap(position)
                    panel.assertSystemText("第二章的手记")
                    panel.tap(position)
                }
                assertTrue("第一章的约定" in panel.labels())
                original.value = false
                panel.advance(32)
                assertTrue("另一份行程" in panel.labels())
                assertFalse("第一章的约定" in panel.labels())
                original.value = true
                panel.advance(32)
                assertTrue("第一章的约定" in panel.labels())
                assertFalse("另一份行程" in panel.labels())
                if (preset == AppearanceThemePreset.MULBERRY) assertFalse("第二章的手记" in panel.labels())
            }) {
                AgentAppTheme(AppearanceSettings(themePreset = preset, blurEnabled = false), applyInterfaceScale = false, couiOverlayHost = false) {
                    AgentHomeScreen(if (original.value) first else second, AgentModelPickerUiState(),
                        conversationKey = if (original.value) "notes" else "trip", onAction = {})
                }
            }
            assertEquals(PixelCopy.SUCCESS, shot.result)
        }
    }

    @Test fun focusKeepsFullTextQueryAndUnsentDraftAcrossDestinations() = capture(AppearanceThemePreset.CELADON) {
        edit("待补充的行程")
        tap(label(R.string.conversation_search_hint))
        edit("建筑")
        assertFalse(pinned.title in labels())
        tap(old.title)
        tap("返回 · old")
        assertEquals("建筑", input())
        tap(label(R.string.history_manage))
        assertEquals("", input())
        edit("徒步")
        tap(label(R.string.action_back))
        assertEquals("建筑", input())
        tap(label(R.string.action_back))
        assertEquals("待补充的行程", input())
        tap(label(R.string.conversation_search_hint))
        assertEquals("建筑", input())
    }

    @Test fun boardReturnsToPreviewWithinTheSelectedFilter() = capture(AppearanceThemePreset.TIDE) {
        tap(label(R.string.board_browse))
        tap(label(R.string.board_running))
        assertFalse(pinned.title in labels())
        tap(running.title)
        assertTrue(running.preview in labels())
        tap(label(R.string.overlay_open_conversation))
        tap("返回 · run")
        assertTrue(running.preview in labels())
        assertFalse(pinned.title in labels())
        tap(label(R.string.conversation_section_pinned))
        assertFalse(running.title in labels())
        assertFalse("已归档样本" in labels())
        tap(pinned.title)
        tap(label(R.string.history_manage))
        tap(label(R.string.action_back))
        assertTrue(pinned.preview in labels())
    }

    @Test fun journalCalendarAnnouncesRecordedDaysAndKeepsDateSelection() = capture(AppearanceThemePreset.MULBERRY, "day-accessibility") {
        val context = RuntimeEnvironment.getApplication()
        val format = java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.FULL)
            .withLocale(context.resources.configuration.locales[0])
        val recorded = context.getString(R.string.journal_day_with_entries, format.format(today))
        val empty = (1..today.lengthOfMonth()).map(today::withDayOfMonth).first { it != today && it != today.minusDays(1) }
        val emptyLabel = format.format(empty)

        fun dateCell(description: String) = nodes().single { node ->
            node.config.getOrNull(SemanticsProperties.Role) == androidx.compose.ui.semantics.Role.RadioButton &&
                description in node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }
        assertTrue(dateCell(recorded).config[SemanticsProperties.Selected])
        assertFalse(dateCell(emptyLabel).config[SemanticsProperties.Selected])
        click(dateCell(emptyLabel))
        advance(8)
        assertTrue(dateCell(emptyLabel).config[SemanticsProperties.Selected])
        assertFalse(dateCell(recorded).config[SemanticsProperties.Selected])
        assertTrue(label(R.string.journal_empty_day) in labels())
        click(dateCell(recorded))
        advance(8)
        assertTrue(dateCell(recorded).config[SemanticsProperties.Selected])
        assertTrue(pinned.title in labels())
    }

    @Test fun journalJumpsToAnOlderMonthAndRestoresThatDay() = capture(AppearanceThemePreset.MULBERRY) {
        tap(label(R.string.journal_date_index))
        assertFalse("已归档样本" in labels())
        tap(old.title)
        assertFalse(pinned.title in labels())
        tap(old.title)
        tap("返回 · old")
        assertTrue(old.title in labels())
        assertFalse(pinned.title in labels())
        tap(label(R.string.history_manage))
        tap(label(R.string.action_back))
        assertFalse(pinned.title in labels())
        tap(label(R.string.action_back))
        assertTrue(pinned.title in labels())
        tap(label(R.string.history_manage))
        tap(label(R.string.action_back))
        assertTrue(old.title in labels())
    }

    @Test fun journalReadingTitleUsesSystemScaleAlongsideCompactControls() {
        val appearance = AppearanceSettings(themePreset = AppearanceThemePreset.MULBERRY, blurEnabled = false)
        for (scale in listOf(1f, 1.3f, 2f)) {
            for ((name, title) in listOf("short" to "Android 17 手记", "long" to "Android 17 手记 · 周五出发前想再确认的几件小事")) {
                val shot = DeviceModeScreens.capture("journal-reading-$name-font" + (scale * 100).toInt(),
                    fontScale = scale, deviceMode = false, act = { panel ->
                        panel.assertSystemText(title, expectedScale = scale)
                        panel.assertSystemText("Example Model", expectedScale = scale.coerceAtMost(1.3f))
                        assertTrue(label(R.string.action_back) in panel.labels())
                        assertTrue(label(R.string.action_new_conversation) in panel.labels())
                    }) {
                    AgentAppTheme(appearance, applyInterfaceScale = false, couiOverlayHost = false) {
                        DeviceModeScreens.Home(listOf(UserMessageUi("first", "周五的出行计划")), title)
                    }
                }
                assertEquals(PixelCopy.SUCCESS, shot.result)
            }
        }
    }

    @Test fun themedBrowsersAtLargeTypeAndInDarkMode() {
        for ((preset, entry) in listOf(AppearanceThemePreset.CELADON to R.string.conversation_search_hint,
            AppearanceThemePreset.TIDE to R.string.board_browse, AppearanceThemePreset.MULBERRY to R.string.journal_date_index)) {
            for (dark in listOf(false, true)) capture(preset, if (dark) "dark" else "font200", dark, if (dark) 1f else 2f) {
                tap(label(entry))
                assertTrue(label(R.string.history_manage) in labels())
                assertTrue(pinned.title in labels())
                if (preset == AppearanceThemePreset.TIDE) tap(pinned.title)
                if (preset == AppearanceThemePreset.MULBERRY && !dark) {
                    tap(old.title)
                    tap(old.title)
                    tap("返回 · old")
                    assertFalse(pinned.title in labels())
                    val title = nodes().single { node ->
                        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { past.year.toString() in it.text }
                    }
                    val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                    assertTrue(title.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
                    assertEquals(1, layouts.single().lineCount)
                }
            }
        }
    }
}
