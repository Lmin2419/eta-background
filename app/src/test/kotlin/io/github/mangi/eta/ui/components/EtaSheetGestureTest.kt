package io.github.mangi.eta.ui.components

import android.app.Application
import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.app.DeviceModeScreens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
/**
 * 底部面板里的手势按真机的触摸事件走（不是读屏点按）：下拉选项能展开、列表能滚，内容比面板高时滚得到最后一项。
 * 2026-12-09 真机反馈：新会话里选工作模式、模型的列表拉不到底（面板固定半屏高，内容被截掉又不能滚）。
 */
class EtaSheetGestureTest {
    @Before fun setUp() = DeviceModeScreens.initEnvironment()

    private fun Stage3TestPanel.center(text: String): Pair<Float, Float> {
        val node = nodes().first { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } }
        val b = node.boundsInRoot
        return b.center.x to b.center.y
    }

    private fun Stage3TestPanel.tap(x: Float, y: Float) {
        val down = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, x, y, down)
        advance(2)
        touch(MotionEvent.ACTION_UP, x, y, down)
        advance(30)
    }

    private fun Stage3TestPanel.has(text: String) =
        nodes().any { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } }

    @Test fun dropdownInSheetOpensWithFingerTap() {
        var picked = -1
        DeviceModeScreens.capture("sheet-dropdown-touch", deviceMode = false, act = { panel ->
            panel.advance(40)
            val (x, y) = panel.center("Model")
            panel.tap(x, y)
            assertTrue("dropdown menu did not open", panel.has("Beta"))
            val (bx, by) = panel.center("Beta")
            panel.tap(bx, by)
            assertEquals(1, picked)
        }) {
            DeviceModeScreens.SettingsProviders {
                EtaSheet(show = true, title = "New session", onDismissRequest = {}) {
                    Column(Modifier.fillMaxWidth()) {
                        EtaOverlayDropdownPreference(title = "Model", items = listOf("Alpha", "Beta", "Gamma"), selectedIndex = 0) { picked = it }
                    }
                }
            }
        }
    }

    @Test fun sheetListScrollsWithFingerDrag() {
        var first by mutableIntStateOf(0)
        DeviceModeScreens.capture("sheet-lazy-scroll-touch", deviceMode = false, act = { panel ->
            panel.advance(40)
            val (x, y) = panel.center("Row 3")
            val down = SystemClock.uptimeMillis()
            panel.touch(MotionEvent.ACTION_DOWN, x, y, down)
            for (step in 1..12) { panel.advance(1); panel.touch(MotionEvent.ACTION_MOVE, x, y - step * 40f, down) }
            panel.touch(MotionEvent.ACTION_UP, x, y - 480f, down)
            panel.advance(60)
            assertTrue("list did not scroll, first visible = $first", first > 0)
        }) {
            DeviceModeScreens.SettingsProviders {
                EtaSheet(show = true, title = "Pick", onDismissRequest = {}) {
                    val state = rememberLazyListState()
                    first = state.firstVisibleItemIndex
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 600.dp), state = state) {
                        items(40) { i -> EtaCheckmarkRow(title = "Row $i", selected = false, onClick = {}) }
                    }
                }
            }
        }
    }

    private fun Stage3TestPanel.drag(x: Float, fromY: Float, toY: Float) {
        val down = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, x, fromY, down)
        val steps = 16
        for (step in 1..steps) { advance(1); touch(MotionEvent.ACTION_MOVE, x, fromY + (toY - fromY) * step / steps, down) }
        touch(MotionEvent.ACTION_UP, x, toY, down)
        advance(60)
    }

    @Test fun newSessionModeListReachesTheLastModeByScrolling() {
        val presets = (1..12).map { io.github.mangi.eta.agent.remote.DesktopAgentPreset("p$it", "Mode $it", "Model, workspace and tools for mode $it", isDefault = it == 1, broken = null) }
        var picked: String? = "unset"
        DeviceModeScreens.capture("sheet-new-session-modes", deviceMode = false, act = { panel ->
            panel.advance(40)
            val height = (panel.root() as android.view.View).height.toFloat()
            val (x, y) = panel.center("Mode 3")
            // 往上拖几次，直到最后一项完整出现在屏幕里。
            repeat(6) {
                val last = panel.nodes().first { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Mode 12" } }
                if (last.boundsInRoot.bottom <= height) return@repeat
                panel.drag(x, y, y - 600f)
            }
            val last = panel.nodes().first { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Mode 12" } }
            assertTrue("last mode stays below the screen: ${last.boundsInRoot} of $height", last.boundsInRoot.bottom <= height)
            panel.tap(last.boundsInRoot.center.x, last.boundsInRoot.center.y)
            val (cx, cy) = panel.center(panel.root().let { (it as android.view.View).context.getString(io.github.mangi.eta.R.string.desktop_preset_create) })
            panel.tap(cx, cy)
            assertEquals("p12", picked)
        }) {
            DeviceModeScreens.SettingsProviders {
                io.github.mangi.eta.ui.screens.desktop.DesktopPresetDialog(presets, onDismiss = {}, onPick = { picked = it })
            }
        }
    }

    /** 电脑会话设置里一个服务商有几十个模型：下拉菜单放不下要能滚，选得到最后一个。 */
    @Test fun longModelDropdownInSheetScrollsToTheLastModel() {
        val models = (1..30).map { "Model $it" }
        var picked = -1
        DeviceModeScreens.capture("sheet-long-dropdown", deviceMode = false, act = { panel ->
            panel.advance(40)
            val height = (panel.root() as android.view.View).height.toFloat()
            val (x, y) = panel.center("Provider")
            panel.tap(x, y)
            assertTrue("dropdown menu did not open", panel.has("Model 2"))
            fun last() = panel.nodes().firstOrNull { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Model 30" } }
            // boundsInRoot 是被菜单裁过的范围：没滚到的项是空矩形，完整露出时和自身高度一样。
            fun visible(node: androidx.compose.ui.semantics.SemanticsNode?) = node != null && node.size.height > 0 &&
                node.boundsInRoot.height >= node.size.height - 1f && node.boundsInRoot.bottom <= height
            // 在菜单中间往上拖，直到最后一项排出来并完整出现在屏幕里。
            val (mx, top) = panel.center("Model 2")
            val my = (top + height) / 2f
            repeat(10) {
                if (visible(last())) return@repeat
                panel.drag(mx, my, my - 400f)
            }
            val node = last()
            assertTrue("last model never scrolled into view: ${node?.boundsInRoot} of $height", visible(node))
            panel.tap(node!!.boundsInRoot.center.x, node.boundsInRoot.center.y)
            assertEquals(29, picked)
        }) {
            DeviceModeScreens.SettingsProviders {
                EtaSheet(show = true, title = "Session", onDismissRequest = {}, scrollContent = true) {
                    EtaOverlayDropdownPreference(title = "Provider", items = models, selectedIndex = 0) { picked = it }
                }
            }
        }
    }

    @Test fun shortSheetWrapsItsContent() {
        DeviceModeScreens.capture("sheet-wraps-content", deviceMode = false, act = { panel ->
            panel.advance(40)
            val height = (panel.root() as android.view.View).height.toFloat()
            val title = panel.nodes().first { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Short" } }
            // 两行内容的面板不该占半屏：标题在屏幕下方三分之一里。
            assertTrue("short sheet title at ${title.boundsInRoot.top} of $height", title.boundsInRoot.top > height * 0.6f)
        }) {
            DeviceModeScreens.SettingsProviders {
                EtaSheet(show = true, title = "Short", onDismissRequest = {}, scrollContent = true) {
                    EtaCheckmarkRow(title = "One", selected = true, onClick = {})
                    EtaCheckmarkRow(title = "Two", selected = false, onClick = {})
                }
            }
        }
    }
}
