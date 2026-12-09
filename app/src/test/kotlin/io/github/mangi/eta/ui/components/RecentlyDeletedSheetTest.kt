package io.github.mangi.eta.ui.components

import android.app.Application
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.data.db.LauncherConversation
import io.github.mangi.eta.ui.model.ConversationModeUi
import io.github.mangi.eta.ui.model.ConversationPaneUiState
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 「最近删除」：能恢复，也能彻底删掉（单条、全部），彻底删除前要确认。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RecentlyDeletedSheetTest {
    private val state = ConversationPaneUiState(listOf(
        ConversationSummaryUi("a", "留着的对话", "", "", mode = ConversationModeUi.Chat, updatedAtMillis = 1)), null, "")
    private val trash = listOf(LauncherConversation("t1", "旧对话一"), LauncherConversation("t2", "旧对话二"))

    private fun Stage3TestPanel.windowNodes(): List<Pair<androidx.compose.ui.platform.ViewRootForTest, SemanticsNode>> {
        val manager = org.robolectric.util.ReflectionHelpers.callStaticMethod<Any>(Class.forName("android.view.WindowManagerGlobal"), "getInstance")
        val views = org.robolectric.util.ReflectionHelpers.getField<List<android.view.View>>(manager, "mViews")
        fun roots(view: android.view.View): List<androidx.compose.ui.platform.ViewRootForTest> = when (view) {
            is androidx.compose.ui.platform.ViewRootForTest -> listOf(view)
            is android.view.ViewGroup -> (0 until view.childCount).flatMap { roots(view.getChildAt(it)) }
            else -> emptyList()
        }
        fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
        return views.flatMap(::roots).flatMap { root ->
            root.measureAndLayoutForTest()
            nodes(root.semanticsOwner.unmergedRootSemanticsNode).map { root to it }
        }
    }
    private fun SemanticsNode.matches(value: String) = config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == value } ||
        config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains(value)
    private fun Stage3TestPanel.has(value: String) = windowNodes().any { it.second.matches(value) }
    private fun Stage3TestPanel.tap(target: Pair<androidx.compose.ui.platform.ViewRootForTest, SemanticsNode>) {
        val (root, node) = target
        val center = node.boundsInRoot.center
        val time = SystemClock.uptimeMillis()
        fun touch(action: Int) {
            val event = MotionEvent.obtain(time, SystemClock.uptimeMillis(), action, center.x, center.y, 0)
            (root as android.view.View).dispatchTouchEvent(event); event.recycle()
        }
        touch(MotionEvent.ACTION_DOWN); advance(2)
        touch(MotionEvent.ACTION_UP); advance(40)
    }
    private fun Stage3TestPanel.press(value: String) =
        tap(windowNodes().lastOrNull { it.second.matches(value) } ?: error("Missing $value"))

    private fun run(block: Stage3TestPanel.(MutableList<Set<String>>, MutableList<Set<String>>) -> Unit) {
        SettingsDataStore.init(RuntimeEnvironment.getApplication())
        val deleted = mutableListOf<Set<String>>()
        val restored = mutableListOf<Set<String>>()
        val actions = PaneManagementActions(recentlyDeleted = flowOf(trash), restore = { restored += it }, deleteForever = { deleted += it })
        val owner = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(owner.get(), false) {
            EtaAppOverlayHost { CompositionLocalProvider(LocalPaneManagement provides actions) {
                ConversationPanePanel(state, 360.dp, rememberLazyListState(), {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
            } }
        }
        try {
            panel.advance(40)
            panel.press("最近删除")
            assertTrue("Trash sheet lists deleted chats", panel.has("旧对话一") && panel.has("旧对话二"))
            panel.block(deleted, restored)
        } finally { panel.close(); owner.pause().stop().destroy() }
    }

    @Test fun deleteOneAsksFirstThenDeletesOnlyThatChat() = run { deleted, _ ->
        val nodes = windowNodes()
        val rowY = nodes.last { it.second.matches("旧对话二") }.second.boundsInRoot.center.y
        val trashIcon = nodes.filter { it.second.matches("删除") }
            .minBy { kotlin.math.abs(it.second.boundsInRoot.center.y - rowY) }
        tap(trashIcon)
        assertTrue("Asks before deleting forever", has("删除 1 个对话？"))
        assertTrue("Nothing deleted before confirming", deleted.isEmpty())
        press("删除")
        assertEquals(listOf(setOf("t2")), deleted)
    }

    @Test fun deleteAllCanBeCancelled() = run { deleted, _ ->
        press("全部删除")
        assertTrue(has("删除 2 个对话？"))
        press("取消")
        advance(40)
        assertTrue("Cancel keeps everything", deleted.isEmpty())
        assertTrue("Back to the trash list", has("旧对话一"))
        press("全部删除")
        press("删除")
        assertEquals(listOf(setOf("t1", "t2")), deleted)
    }

    @Test fun restoreStillWorks() = run { _, restored ->
        val nodes = windowNodes()
        val rowY = nodes.last { it.second.matches("旧对话一") }.second.boundsInRoot.center.y
        tap(nodes.filter { it.second.matches("恢复") }.minBy { kotlin.math.abs(it.second.boundsInRoot.center.y - rowY) })
        assertEquals(listOf(setOf("t1")), restored)
    }
}
