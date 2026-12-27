package io.github.mangi.eta.ui.app.hub

import io.github.mangi.eta.testing.awaitFor
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.model.AppearanceThemePreset
import io.github.mangi.eta.ui.app.AgentAppTheme
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.EtaAppOverlayHost
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.model.ConversationModeUi
import io.github.mangi.eta.ui.model.ConversationPaneUiState
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import io.github.mangi.eta.ui.screens.tasks.CommonTasksScreen
import io.github.mangi.eta.ui.app.CommonTasksStore
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.junit.After
import io.github.mangi.eta.ui.components.flushMainLooperAfterTest

/** 20 号方案 L2、L3：同一类东西操作方式一样——长按和「⋯」是同一个菜单；看起来能点的就能点。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
class SameMenuEverywhereTest {
    /** 建了活动的测试最后把主线程消息跑完，见 [flushMainLooperAfterTest]。 */
    @After fun flushMainLooper() = flushMainLooperAfterTest()

    @Before fun setUp() = DeviceModeScreens.initEnvironment()

    private fun Stage3TestPanel.texts() = nodes().flatMap { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }
    private fun Stage3TestPanel.withText(text: String) =
        nodes().first { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } }
    private fun longPress(node: SemanticsNode) {
        var target: SemanticsNode? = node
        while (target?.config?.getOrNull(SemanticsActions.OnLongClick) == null) target = target?.parent ?: error("no long click")
        assertTrue(target.config[SemanticsActions.OnLongClick].action!!.invoke())
    }

    /** 三套主题首页长按一条对话，弹的菜单和「全部对话」里长按的一样（首页没有多选）。 */
    @Test fun themedHomesLongPressAConversationForTheSameMenu() {
        val row = ConversationSummaryUi("trip", "旅行预算", "正在整理车票和住宿费用。", "12:00", System.currentTimeMillis(),
            ConversationModeUi.Chat)
        val renamed = mutableListOf<String>()
        val actions = ChatHubActions({}, {}, {}, {}, {}, { renamed += it.id }, {}, {}, {}, {}, {}, {}, {}, {})
        for (preset in listOf(AppearanceThemePreset.CELADON, AppearanceThemePreset.TIDE, AppearanceThemePreset.MULBERRY)) {
            val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
            val app = activity.get()
            val panel = Stage3TestPanel(app, blur = false) {
                AgentAppTheme(AppearanceSettings(themePreset = preset, blurEnabled = false), applyInterfaceScale = false, couiOverlayHost = false) {
                    ChatHubTab(ConversationPaneUiState(listOf(row), null, ""), null, actions)
                }
            }
            try {
                panel.advance(5)
                assertFalse(app.getString(R.string.action_rename) in panel.texts())
                longPress(panel.withText(row.title))
                panel.advance(30)
                val texts = panel.texts()
                for (item in listOf(R.string.eta_pin, R.string.eta_move_to_group, R.string.action_rename, R.string.action_export, R.string.action_delete))
                    assertTrue("${preset.key}：菜单里有 ${app.getString(item)}", app.getString(item) in texts)
                assertFalse("${preset.key}：首页没有多选", app.getString(R.string.conversation_select_multiple) in texts)
                panel.click(panel.withText(app.getString(R.string.action_rename)))
                panel.advance(20)
                assertEquals("${preset.key}：点改名改的是这一条", "trip", renamed.removeLastOrNull())
            } finally {
                runCatching { panel.close() }
                runCatching { activity.pause().stop().destroy() }
            }
        }
    }

    /** 看板刊头的「进行中」数字能点，进任务页（L3）。 */
    @Test fun boardMastheadNumberOpensTasks() {
        var openedTasks = 0
        val actions = ChatHubActions({}, {}, { openedTasks++ }, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val app = activity.get()
        val panel = Stage3TestPanel(app, blur = false) {
            AgentAppTheme(AppearanceSettings(themePreset = AppearanceThemePreset.TIDE, blurEnabled = false), applyInterfaceScale = false, couiOverlayHost = false) {
                ChatHubTab(ConversationPaneUiState(emptyList(), null, ""), null, actions)
            }
        }
        try {
            panel.advance(5)
            panel.click(panel.withText(app.getString(R.string.board_running)))
            assertEquals(1, openedTasks)
        } finally {
            runCatching { panel.close() }
            runCatching { activity.pause().stop().destroy() }
        }
    }

    /** 常用任务：长按卡片和「⋯」弹同一个玻璃小窗（以前「⋯」弹半窗、长按没反应）。 */
    @Test fun commonTaskLongPressAndMoreOpenTheSameMenu() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val app = activity.get()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val saved = JSONArray().put(JSONObject().put("id", "saved-1").put("name", "整理周报")
            .put("instruction", "把本周的笔记整理成周报").put("shortcutToken", UUID.randomUUID().toString()))
        File(app.applicationContext.filesDir, "common_tasks.json").writeText(JSONObject().put("version", 1).put("tasks", saved).toString())
        val store = CommonTasksStore(app, scope)
        store.refresh()
        val panel = Stage3TestPanel(app, blur = false) { EtaAppOverlayHost { CommonTasksScreen(store, {}, {}, embedded = true) } }
        val menuItems = listOf(R.string.common_tasks_edit, R.string.common_tasks_copy, R.string.common_tasks_pin, R.string.common_tasks_delete)
            .map(app::getString)
        try {
            check(awaitFor(600, { !store.busy }) { panel.advance() })
            panel.advance(20)
            assertEquals(1, store.tasks.size)
            longPress(panel.withText("整理周报"))
            panel.advance(30)
            val byLongPress = panel.texts().filter { it in menuItems }
            assertEquals(menuItems.toSet(), byLongPress.toSet())
            panel.click(panel.withText(app.getString(R.string.common_tasks_copy)))
            panel.advance(30)
            assertTrue("点「复制一份」打开编辑", app.getString(R.string.common_tasks_save) in panel.texts())
        } finally { runCatching { panel.close() }; scope.cancel(); runCatching { activity.pause().stop().destroy() } }
    }
}
