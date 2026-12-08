package io.github.mangi.eta.ui.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.model.AppearanceThemePreset
import io.github.mangi.eta.ui.app.hub.ChatHubActions
import io.github.mangi.eta.ui.app.hub.ChatHubTab
import io.github.mangi.eta.ui.app.hub.HubLaunch
import io.github.mangi.eta.ui.app.hub.HubTab
import io.github.mangi.eta.ui.components.EtaOverlayBackHandler
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.model.ConversationModeUi
import io.github.mangi.eta.ui.model.ConversationPaneUiState
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import io.github.mangi.eta.ui.navigation.AgentNavigator
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.navigation.EtaLevelHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import org.junit.After
import io.github.mangi.eta.ui.components.flushMainLooperAfterTest

/** 20 号方案 L1：「返回回到哪」总表（[HomeBackRules] 的 KDoc）每一行一条测试。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
class HomeBackRulesTest {
    /** 建了活动的测试最后把主线程消息跑完，见 [flushMainLooperAfterTest]。 */
    @After fun flushMainLooper() = flushMainLooperAfterTest()

    @Before fun setUp() = DeviceModeScreens.initEnvironment()

    private val exists = { id: String -> id == "trip" }

    /** 第 1 行：首页的电脑、我等标签 → 首页的「对话」标签。 */
    @Test fun otherHubTabsReturnToTheChatTab() {
        HubTab.entries.filter { it != HubTab.Chat }.forEach { assertEquals(HubTab.Chat, HubLaunch.backTarget(it)) }
    }

    /** 第 2 行：首页的「对话」标签 → 退到后台（交给系统）。 */
    @Test fun chatTabLeavesTheApp() = assertNull(HubLaunch.backTarget(HubTab.Chat))

    /** 第 3 行：对话页 → 首页，对话保持选中（不清来处，首页上点一下就回来）。 */
    @Test fun conversationReturnsToTheHub() {
        assertEquals(HomeBackRules.ChatBack.ToHub(forgetReturn = false), HomeBackRules.fromChat(false, "trip", null, exists))
        assertTrue(HomeBackRules.previewsHub(false, "trip", null, exists))
    }

    /** 第 4 行：在对话里点「+」开的新对话 → 原来那个对话；原来那个被删了就回首页并清掉来处。 */
    @Test fun newChatReturnsToTheConversationItCameFrom() {
        assertEquals(HomeBackRules.ChatBack.ToConversation("trip"), HomeBackRules.fromChat(false, null, "trip", exists))
        assertFalse("回原来那个对话时不预览首页", HomeBackRules.previewsHub(false, null, "trip", exists))
        assertEquals(HomeBackRules.ChatBack.ToHub(forgetReturn = true), HomeBackRules.fromChat(false, null, "deleted", exists))
        assertEquals(HomeBackRules.ChatBack.ToHub(forgetReturn = true), HomeBackRules.fromChat(false, null, null, exists))
    }

    /** 第 5 行：从设置搜索点进的对话 → 设置搜索（优先于其它规则，也不预览首页）。 */
    @Test fun conversationFromSettingsSearchReturnsToSearch() {
        assertEquals(HomeBackRules.ChatBack.ToSettingsSearch, HomeBackRules.fromChat(true, "trip", "trip", exists))
        assertFalse(HomeBackRules.previewsHub(true, "trip", null, exists))
    }

    /** 第 6 行：全部对话 → 对话首页（系统返回键，三套主题首页都是这样）。 */
    @Test fun allConversationsReturnsToTheThemedHome() {
        val row = ConversationSummaryUi("trip", "旅行预算", "正在整理车票和住宿费用。", "12:00", System.currentTimeMillis(),
            ConversationModeUi.Chat)
        val actions = ChatHubActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
        val app = RuntimeEnvironment.getApplication()
        for (preset in listOf(AppearanceThemePreset.CELADON, AppearanceThemePreset.TIDE, AppearanceThemePreset.MULBERRY)) {
            val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
            val panel = Stage3TestPanel(activity.get(), blur = false) {
                AgentAppTheme(AppearanceSettings(themePreset = preset, blurEnabled = false), applyInterfaceScale = false, couiOverlayHost = false) {
                    ChatHubTab(ConversationPaneUiState(listOf(row), null, ""), null, actions)
                }
            }
            fun described(label: String) = panel.nodes().filter { label in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
            val back = app.getString(R.string.action_back)
            try {
                panel.advance(5)
                assertTrue("${preset.key}：首页没有返回按钮", described(back).isEmpty())
                // Search now opens global results; the All Conversations action owns this return path.
                val label = app.getString(R.string.theme_all_conversations)
                panel.click(panel.nodes().first { n ->
                    n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } ||
                        label in n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                })
                panel.advance(40)
                assertTrue("${preset.key}：进了全部对话", described(back).isNotEmpty())
                activity.get().onBackPressedDispatcher.onBackPressed()
                panel.advance(40)
                assertTrue("${preset.key}：系统返回回到主题首页", described(back).isEmpty())
            } finally {
                runCatching { panel.close() }
                runCatching { activity.pause().stop().destroy() }
            }
        }
    }

    /** 第 7 行：多选、看图、小窗等浮层 → 先退出这一层，再按一次才离开对话页。 */
    @Test fun overlaysCloseBeforeTheConversationLeaves() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        var deep by mutableStateOf(true)
        var overlay by mutableStateOf(true)
        var overlayBacks by mutableIntStateOf(0)
        val panel = Stage3TestPanel(activity.get(), blur = false) {
            val state = rememberNavigationEventState(NavigationEventInfo.None)
            EtaLevelHost(deep = deep, backState = state, base = { Text("首页") }) {
                NavigationBackHandler(state, isBackEnabled = deep, onBackCompleted = { deep = false })
                Box { EtaOverlayBackHandler(overlay) { overlayBacks++; overlay = false } }
                Text("对话")
            }
        }
        try {
            panel.advance(5)
            activity.get().onBackPressedDispatcher.onBackPressed(); panel.advance(5)
            assertEquals(1, overlayBacks)
            assertTrue("第一下只关浮层", deep)
            activity.get().onBackPressedDispatcher.onBackPressed(); panel.advance(5)
            assertFalse("第二下离开对话页", deep)
        } finally {
            runCatching { panel.close() }
            runCatching { activity.pause().stop().destroy() }
        }
    }

    /** 第 8 行：分享进来、开始角色故事 → 直接到首页（整页栈和窗口一起清掉，不逐层退）。 */
    @Test fun sharedContentAndNewStoriesJumpStraightHome() {
        val stack = navBackStackOf(AppRoute.Home, AppRoute.Characters, AppRoute.CharacterDetail("c1"))
        val windows = navBackStackOf(AppRoute.Skills)
        val navigator = AgentNavigator(stack, windows)
        navigator.popToHome()
        assertEquals(listOf<Any>(AppRoute.Home), stack.toList())
        assertTrue(windows.isEmpty())
        assertFalse("首页再按返回交给首页自己处理", navigator.pop())
    }
}
