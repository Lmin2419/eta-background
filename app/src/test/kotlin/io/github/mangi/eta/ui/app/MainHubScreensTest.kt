package io.github.mangi.eta.ui.app

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import io.github.mangi.eta.ui.app.hub.ChatHubActions
import io.github.mangi.eta.ui.app.hub.ChatHubTab
import io.github.mangi.eta.ui.app.hub.HubBadges
import io.github.mangi.eta.ui.app.hub.HubLaunch
import io.github.mangi.eta.ui.app.hub.HubTab
import io.github.mangi.eta.ui.app.hub.MainHub
import io.github.mangi.eta.ui.app.hub.MeHubActions
import io.github.mangi.eta.ui.app.hub.MeHubState
import io.github.mangi.eta.ui.app.hub.MeHubTab
import io.github.mangi.eta.ui.components.LocalPaneWorkspace
import io.github.mangi.eta.ui.components.PaneDesktopSession
import io.github.mangi.eta.ui.components.PaneWorkspaceActions
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.model.ConversationGroupUi
import io.github.mangi.eta.ui.model.ConversationModeUi
import io.github.mangi.eta.ui.model.ConversationPaneUiState
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import io.github.mangi.eta.ui.model.TaskVisualStatus
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 16 号方案：主页（对话、我两个标签）的截图（浅色、深色、200% 字体），存到 build/reports/device-mode/hub-*.png；
 * 以及打开 App 进哪、返回去哪的规则。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MainHubScreensTest {
    @Before fun setUp() = DeviceModeScreens.initEnvironment()

    private val now = System.currentTimeMillis()
    private fun row(id: String, title: String, preview: String, ago: Long, group: String? = null, pinned: Boolean = false) =
        ConversationSummaryUi(id, title, preview, "", mode = ConversationModeUi.Chat, groupId = group, updatedAtMillis = now - ago,
            isPinned = pinned, pinnedAt = if (pinned) now - ago else null)
    private val pane = ConversationPaneUiState(listOf(
        row("a", "整理本周工作进展", "好的，本周三个项目的进展如下…", 20 * 60_000, pinned = true),
        row("b", "查一下明天的天气", "明天多云转晴，最高 18 度", 3 * 3600_000),
        row("c", "把会议纪要改成待办清单", "已整理成 7 条待办", 26 * 3600_000),
        row("d", "旅行行程规划", "第三天建议早点出发…", 4 * 86400_000),
        row("w1", "季度复盘提纲", "", 2 * 3600_000, "work"),
    ), null, "", listOf(ConversationGroupUi("work", "工作", 0, conversationCount = 1)))
    private val workspace = PaneWorkspaceActions(onDesktop = {}, desktopName = "my-mac", desktopOnline = true,
        desktopSessions = listOf(PaneDesktopSession("d1", "修长会话往上翻", now - 5 * 60_000, TaskVisualStatus.Running)))

    private val chatActions = ChatHubActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
    private val meActions = MeHubActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})

    @Composable
    private fun Hub(tab: HubTab) {
        CompositionLocalProvider(LocalPaneWorkspace provides workspace) {
            MainHub(tab, {}, HubBadges(tasks = 2, desktop = 1)) { current ->
                when (current) {
                    HubTab.Chat -> ChatHubTab(pane, "示例模型 · 深度思考", chatActions)
                    else -> MeHubTab(MeHubState("示例模型 · 深度思考", conversationsToday = 3, tasksRunning = 2, desktopToday = 5,
                        permissionsPending = 0), meActions)
                }
            }
        }
    }

    private fun Stage3TestPanel.texts(): List<String> = nodes().flatMap { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    }

    private fun shoot(name: String, tab: HubTab, expect: List<String>) {
        listOf(Triple("light", false, 1f), Triple("dark", true, 1f), Triple("font200", false, 2f)).forEach { (suffix, dark, scale) ->
            var seen = emptyList<String>()
            val shot = DeviceModeScreens.capture("hub-$name-$suffix", dark = dark, fontScale = scale, deviceMode = false,
                act = { seen = it.texts() }) { Hub(tab) }
            assertEquals(android.view.PixelCopy.SUCCESS, shot.result)
            assertTrue("hub-$name-$suffix must not be blank", shot.ink > 300)
            expect.forEach { e -> assertTrue("hub-$name-$suffix 缺少「$e」：$seen", seen.any { e in it }) }
        }
    }

    @Test fun chatTab() = shoot("chat", HubTab.Chat, listOf("整理本周工作进展", "Ask anything", "Chats", "Tasks", "Computer", "Me"))

    @Test fun meTab() = shoot("me", HubTab.Me, listOf("Default model", "示例模型", "Skills", "All permissions ready", "Settings"))

    @Test fun launchAndBackRules() {
        val t0 = 10_000_000L
        // 冷启动：上次在对话页、离开不到半小时 → 回到对话；超过半小时或上次在主页 → 主页。
        assertFalse(HubLaunch.showHubOnColdStart(t0, leftInChat = true, nowMs = t0 + 10 * 60_000))
        assertTrue(HubLaunch.showHubOnColdStart(t0, leftInChat = true, nowMs = t0 + 31 * 60_000))
        assertTrue(HubLaunch.showHubOnColdStart(t0, leftInChat = false, nowMs = t0 + 60_000))
        assertTrue(HubLaunch.showHubOnColdStart(0L, leftInChat = true, nowMs = t0))
        // 从后台回来：超过半小时且停在对话页、不在输出 → 回主页。
        assertTrue(HubLaunch.returnToHubOnResume(t0, t0 + 40 * 60_000, inChat = true, streaming = false))
        assertFalse(HubLaunch.returnToHubOnResume(t0, t0 + 40 * 60_000, inChat = true, streaming = true))
        assertFalse(HubLaunch.returnToHubOnResume(t0, t0 + 5 * 60_000, inChat = true, streaming = false))
        // 主页上返回：先回「对话」标签，再退到后台。
        assertEquals(HubTab.Chat, HubLaunch.backTarget(HubTab.Me))
        assertNull(HubLaunch.backTarget(HubTab.Chat))
        mutableStateOf(0)
    }
}
