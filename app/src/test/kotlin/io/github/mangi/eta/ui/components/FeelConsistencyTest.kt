package io.github.mangi.eta.ui.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.junit.After

/** 20 号方案 20.3：整页列表的回弹和到底触感、触感开关对所有触感都生效。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class FeelConsistencyTest {
    /** 建了活动的测试最后把主线程消息跑完，见 [flushMainLooperAfterTest]。 */
    @After fun flushMainLooper() = flushMainLooperAfterTest()

    private val sources = File("src/main/kotlin/io/github/mangi/eta")

    /** 可以滚的整页列表都挂了回弹 + 到底触感（第 5 节规则 4）。小框里的短列表不在表里。 */
    @Test fun fullPageListsBounceAndBuzzAtTheEnd() {
        val pages = listOf(
            "ui/app/hub/PangHome.kt", "ui/app/hub/ProjectsHubTab.kt", "ui/app/hub/PangDrawer.kt", "ui/app/hub/SettingsSearch.kt", "ui/app/hub/JournalHome.kt",
            "ui/app/hub/FocusHome.kt", "ui/app/hub/TaskBoardHome.kt", "ui/components/ConversationPanePanel.kt",
            "ui/components/HomeEmptyState.kt", "ui/screens/tasks/CommonTasksScreen.kt",
        )
        val missing = pages.filter { "etaPageScroll()" !in File(sources, it).readText() }
        assertTrue("没挂回弹的整页列表：$missing", missing.isEmpty())
        // 任务页三个标签页的列表都要有。
        val tasks = File(sources, "ui/screens/tasks/TasksScreen.kt").readText()
        assertTrue("saved tab delegates to its scrollable page", "else -> CommonTasksScreen(" in tasks)
        assertEquals(2, Regex("""LazyColumn\(Modifier\.fillMaxSize\(\)\.etaPageScroll\(\)""").findAll(tasks).count())
    }

    @Test fun hapticSwitchAlsoGatesComposeHaptics() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        var calls = 0
        val platform = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) { calls++ }
        }
        var gated: HapticFeedback? = null
        val panel = Stage3TestPanel(activity.get(), blur = false) {
            CompositionLocalProvider(LocalHapticFeedback provides platform) {
                ProvideEtaHapticFeedback { gated = LocalHapticFeedback.current }
            }
        }
        try {
            panel.advance(3)
            EtaHaptics.setEnabled(activity.get(), true)
            gated!!.performHapticFeedback(HapticFeedbackType.LongPress)
            assertEquals(1, calls)
            EtaHaptics.setEnabled(activity.get(), false)
            gated!!.performHapticFeedback(HapticFeedbackType.LongPress)
            gated!!.performHapticFeedback(HapticFeedbackType.Confirm)
            assertEquals("关掉「触感」后长按、确认都不振", 1, calls)
        } finally {
            EtaHaptics.setEnabled(activity.get(), true)
            runCatching { panel.close() }
            runCatching { activity.pause().stop().destroy() }
        }
    }
}
