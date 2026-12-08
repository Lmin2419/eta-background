package io.github.mangi.eta.ui.app

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.model.AppearanceThemePreset
import io.github.mangi.eta.ui.app.hub.ChatHubActions
import io.github.mangi.eta.ui.app.hub.ChatHubTab
import io.github.mangi.eta.ui.app.hub.HubBadges
import io.github.mangi.eta.ui.app.hub.HubTab
import io.github.mangi.eta.ui.app.hub.MainHub
import io.github.mangi.eta.ui.app.hub.MeHubActions
import io.github.mangi.eta.ui.app.hub.MeHubState
import io.github.mangi.eta.ui.app.hub.MeHubTab
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.model.AgentChatUiState
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.AgentModelPickerUiState
import io.github.mangi.eta.ui.model.ConversationModeUi
import io.github.mangi.eta.ui.model.ConversationPaneUiState
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import io.github.mangi.eta.ui.model.PermissionHealthUiState
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.screens.home.AgentHomeScreen
import java.io.File
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 字号体检：把主要页面上每一段文字实际排出来的字号、字重、行高写到 build/reports/font-audit/，
 * 用来对照「同一种角色（页面标题、行标题、说明、分组小标题）在各页、各主题是不是同一个字号」。
 * 同时检查几条硬规则（见 [FontRules]）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FontAuditTest {
    @Before fun setUp() = DeviceModeScreens.initEnvironment()

    private val now = System.currentTimeMillis()
    private fun row(id: String, title: String, preview: String, ago: Long, group: String? = null, pinned: Boolean = false) =
        ConversationSummaryUi(id, title, preview, "", mode = ConversationModeUi.Chat, groupId = group, updatedAtMillis = now - ago,
            isPinned = pinned, pinnedAt = if (pinned) now - ago else null)
    private val pane = ConversationPaneUiState(listOf(
        row("a", "整理本周工作进展", "好的，本周三个项目的进展如下…", 20 * 60_000, pinned = true),
        row("b", "查一下明天的天气", "明天多云转晴，最高 18 度", 3 * 3600_000),
        row("c", "把会议纪要改成待办清单", "已整理成 7 条待办", 26 * 3600_000),
        row("w1", "季度复盘提纲", "", 2 * 3600_000, "work"),
    ), null, "", listOf(io.github.mangi.eta.ui.model.ConversationGroupUi("work", "工作", 0, conversationCount = 1)))
    private val chatActions = ChatHubActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
    private val meActions = MeHubActions({}, {}, {}, {}, {}, {}, {}, {}, {})
    private val chat = AgentChatUiState(messages = listOf(UserMessageUi("u1", "帮我整理本周的工作进展"),
        AgentMessageUi("a1", "好的，本周三个项目的进展如下：\n\n1. **手机端改版**：设置页换上新的骨架。\n2. **电脑同步**：会话列表自动刷新。")),
        input = "", isStreaming = false, thinkingEnabled = false)

    data class Entry(val page: String, val text: String, val size: Float, val weight: Int, val line: Float, val top: Int)

    private fun Stage3TestPanel.entries(page: String): List<Entry> = nodes().flatMap { node ->
        val results = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        val top = node.boundsInRoot.top.toInt()
        results.map { layout ->
            val style = layout.layoutInput.style
            // 固定字重字体族（EtaFixedWeight）不管请求的字重，按它实际的 600 记。
            val weight = if (style.fontFamily == io.github.mangi.eta.ui.theme.EtaFixedWeight.Bold) 700 else if (style.fontFamily == io.github.mangi.eta.ui.theme.EtaFixedWeight.SemiBold) 600 else style.fontWeight?.weight ?: 400
            Entry(page, layout.layoutInput.text.text.replace('\n', ' ').take(28), style.fontSize.value,
                weight, style.lineHeight.value, top)
        }
    }.distinctBy { Triple(it.text, it.size, it.top) }.sortedBy { it.top }

    private fun audit(page: String, preset: AppearanceThemePreset = AppearanceThemePreset.CLASSIC, content: @Composable () -> Unit): List<Entry> {
        var found = emptyList<Entry>()
        DeviceModeScreens.capture("font-$page", deviceMode = false, act = { panel -> panel.advance(30); found = panel.entries(page) }) {
            AgentAppTheme(AppearanceSettings(themePreset = preset, blurEnabled = false), applyInterfaceScale = false, couiOverlayHost = false) {
                content()
            }
        }
        return found
    }

    @Composable
    private fun Hub(tab: HubTab) {
        MainHub(tab, {}, HubBadges(tasks = 2)) { current ->
            if (current == HubTab.Chat) ChatHubTab(pane, "示例模型 · 深度思考", chatActions)
            else DeviceModeScreens.SettingsProviders(LocalAppearanceSettings.current) {
                MeHubTab(MeHubState("示例模型 · 深度思考", 3, 2, 5, permissions = PermissionHealthUiState(emptyList())), meActions)
            }
        }
    }

    @Test fun uiTextUsesTheTypographyScale() {
        val ui = File("src/main/kotlin/io/github/mangi/eta/ui")
        org.junit.Assert.assertTrue(ui.isDirectory)
        val numericSp = Regex("""(?<![\w.])\d+(?:\.\d+)?\.sp\b""")
        val offenders = ui.walkTopDown().onEnter { it.name != "theme" }.filter { it.extension == "kt" }.flatMap { source ->
            source.readLines().asSequence().mapIndexedNotNull { index, line ->
                val text = line.substringBefore("//").trim()
                val mathPlaceholder = source.name == "MarkdownMathContent.kt" &&
                    text in setOf("fontSize = 1.sp,", "lineHeight = 1.sp,")
                if (!mathPlaceholder && numericSp.containsMatchIn(text)) "${source.name}:${index + 1}" else null
            }
        }.toList()
        org.junit.Assert.assertTrue(offenders.joinToString(), offenders.isEmpty())
    }

    @Test fun dumpAllPages() {
        val all = mutableListOf<Entry>()
        for (preset in AppearanceThemePreset.entries) {
            all += audit("home-" + preset.key, preset) { Hub(HubTab.Chat) }
            all += audit("me-" + preset.key, preset) { Hub(HubTab.Me) }
            all += audit("chat-" + preset.key, preset) {
                AgentHomeScreen(chat, AgentModelPickerUiState(), conversationKey = "c", onAction = {})
            }
        }
        all += audit("settings") { DeviceModeScreens.Settings() }
        all += audit("appearance") { DeviceModeScreens.Appearance() }
        all += audit("new-chat") { DeviceModeScreens.Home(emptyList(), title = null) }
        all += audit("desktop-chat") { DeviceModeScreens.DesktopChat() }
        val out = File("build/reports/font-audit/entries.tsv")
        out.parentFile?.mkdirs()
        out.writeText(all.joinToString("\n") { "${it.page}\t${it.size}\t${it.weight}\t${it.line}\t${it.top}\t${it.text}" })
        FontRules.check(all)
    }
}

/** 2026120302 字号核对定下的规则：同一种角色在各页、各主题同一个字号。 */
internal object FontRules {
    fun check(all: List<FontAuditTest.Entry>) {
        fun sizes(page: String, text: String) = all.filter { it.page == page && it.text == text && it.top > 0 }.map { it.size }.toSet()
        val homes = all.map { it.page }.filter { it.startsWith("home-") }.distinct()
        val chats = all.map { it.page }.filter { it.startsWith("chat-") }.distinct()
        val mes = all.map { it.page }.filter { it.startsWith("me-") }.distinct()
        val problems = mutableListOf<String>()
        // 对话列表的行标题：17（和设置行一样）。
        for (page in homes) sizes(page, "整理本周工作进展").let { if (it != setOf(17f)) problems += "$page 行标题 $it" }
        // 分组小标题（置顶、今天、最近）：13。
        for (page in homes) for (label in listOf("置顶", "今天", "最近")) sizes(page, label).let { if (it.isNotEmpty() && it != setOf(13f)) problems += "$page 「$label」 $it" }
        // 你发的消息和回答同一个字号。
        for (page in chats) {
            val user = sizes(page, "帮我整理本周的工作进展")
            val answer = all.filter { it.page == page && it.text.startsWith("好的，本周三个项目") }.map { it.size }.toSet()
            if (user != answer || user.isEmpty()) problems += "$page 你发的 $user / 回答 $answer"
        }
        // 「我」的页面标题：34（手记显示「设置目录」，也是 34）。
        for (page in mes) {
            val title = sizes(page, "我") + sizes(page, "设置目录")
            if (34f !in title) problems += "$page 页面标题 $title"
        }
        // 二级页面（设置、外观）的大标题和一级页面一样：34 Bold。
        for ((page, title) in listOf("settings" to "设置", "appearance" to "外观与主题")) {
            val large = all.filter { it.page == page && it.text == title && it.size == 34f }.map { it.weight }.toSet()
            if (large != setOf(700)) problems += "$page 大标题字重 $large"
        }
        // 不出现半号字（13.5 之类）。
        all.filter { it.size % 1f != 0f }.forEach { problems += "${it.page} 半号字 ${it.size}「${it.text}」" }
        org.junit.Assert.assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }
}
