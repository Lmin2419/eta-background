package io.github.mangi.eta.agent.overlay

import android.app.Application
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.tool.PlanTool
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.theme.EtaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * 展开的卡片翻页（2026122602，用户反馈「点开三个点没有过渡动画」）：药丸和岛都逐帧量卡片的高度，
 * 帧图在 build/reports/eta-stage3/pages/。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h640dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapsulePagesTest {
    private class Stage(island: Boolean, dark: Boolean = false, reduce: Boolean = false, tasks: Int = 2, fontScale: Float = 1f) {
        val host = Robolectric.buildActivity(ComponentActivity::class.java).also { DeviceModeScreens.initEnvironment() }.setup().visible()
        var expanded by mutableStateOf(true)
        var selected by mutableStateOf("a")
        var stopped = 0
        var opened = 0
        val sizes = mutableListOf<Int>()
        val items = listOf(OverlayTaskItem("a", "整理本周笔记"), OverlayTaskItem("b", "复核明天行程")).take(tasks)
        val plan = if (island) checkNotNull(IslandPlan.of(CameraHole(205, 24, 26, 26), 411, 1f, 48)) else null
        var state by mutableStateOf(AgentOverlayState(plan = PlanTool.Progress(2, 5, "把常点的那杯加进购物车")))
        val panel = Stage3TestPanel(host.get(), dark = dark, fontScale = fontScale, reduceMotion = reduce, blur = false) {
            Box(Modifier.fillMaxSize().background(EtaTheme.colors.surfaceSunken), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.width(360.dp).padding(top = (plan?.top ?: 12).dp), propagateMinConstraints = true) {
                    AgentOverlayCapsule(state, expanded, false,
                        { expanded = !expanded }, {}, {}, {}, { stopped++ }, {}, {}, tasks = items, selectedTaskId = selected,
                        onSelectTask = { selected = it }, onOpenConversation = { opened++ }, onExpandedHeight = { sizes += it },
                        island = plan, fullscreen = false)
                }
            }
        }
        fun text(id: Int) = host.get().getString(id)
        fun find(id: Int) = panel.nodes().filter { node -> text(id).let { it in node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() } }
        fun click(id: Int) = panel.click(find(id).first())
        /** 这一帧画出来的卡片下沿。 */
        fun bottom(): Float = if (plan != null) checkNotNull(panel.nodes().firstNotNullOf { it.config.getOrNull(IslandShapeKey) }().drop).bottom
            else panel.nodes().first { it.config.getOrNull(SemanticsProperties.TestTag) == TASK_CAPSULE_TAG }.layoutInfo.coordinates.boundsInRoot().bottom
        fun close() { panel.close(); host.pause().stop().destroy() }
    }

    /** 一帧一帧走到底：高度只朝一个方向变，不跳；返回走了几帧才停。 */
    private fun Stage.follow(name: String, to: Boolean): Int {
        var last = bottom()
        val first = last
        var moved = 0
        val steps = mutableListOf<Float>()
        repeat(40) { frame ->
            panel.advance()
            if (frame % 2 == 0) panel.capture("pages/$name/${(frame + 1).toString().padStart(3, '0')}")
            val now = bottom()
            val step = now - last
            steps += step
            assertTrue("$name 第 $frame 帧往回走了：$last → $now", if (to) step >= -0.6f else step <= 0.6f)
            if (abs(step) > 0.4f) moved = frame + 1
            last = now
        }
        assertTrue("$name 没有变高变矮", abs(last - first) > 40f)
        assertTrue("$name 一帧就跳过去了：$steps", steps.maxOf(::abs) < abs(last - first) * 0.3f)
        assertTrue("$name 收尾跳了一下：$steps", abs(steps.last { abs(it) > 0.01f }) <= 1.5f)
        return moved
    }

    private fun run(name: String, stage: Stage) = with(stage) {
        try {
            panel.advance(60)
            val main = bottom()
            val before = sizes.last()
            sizes.clear()
            click(R.string.action_more)
            val opening = follow("$name/more", to = true)
            assertTrue("$name 打开用了 $opening 帧", opening in 10..34)
            assertEquals("窗口只变大一次，一开始就够高", 1, sizes.distinct().size)
            assertTrue(sizes.last() > before)
            assertTrue("翻完只剩一页", find(R.string.overlay_supplement_short).isEmpty())
            val menu = bottom()
            // 停止确认，再退回菜单，再退回第一页，都是同一条路。
            click(R.string.action_stop)
            follow("$name/confirm", to = false)
            assertEquals("还没确认，任务不能停", 0, stopped)
            click(R.string.action_back)
            follow("$name/confirm-back", to = true)
            assertEquals(menu, bottom(), 1f)
            sizes.clear()
            click(R.string.action_back)
            follow("$name/back", to = false)
            assertEquals("回到原来那么高", main, bottom(), 1f)
            assertEquals("窗口等动画走完才变小，也只变一次", listOf(before), sizes.distinct())
        } finally { close() }
    }

    @Test fun pillTurnsPagesWithoutAJump() = run("pill", Stage(island = false))
    @Test fun islandTurnsPagesWithoutAJump() = run("island", Stage(island = true))
    @Test fun darkPillTurnsPagesWithoutAJump() = run("pill-dark", Stage(island = false, dark = true))

    @Test fun stopIsVisibleBesideMoreAndStillNeedsConfirmation() {
        for (island in listOf(false, true)) with(Stage(island)) {
            try {
                panel.advance(60)
                val stop = find(R.string.overlay_stop_task).single().boundsInRoot
                assertTrue(stop.width >= 44f && stop.height >= 44f)
                assertTrue(stop.right <= find(R.string.action_more).single().boundsInRoot.left)
                assertTrue("展开就能看到停止任务", panel.nodes().any { node ->
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text(R.string.overlay_stop_task) } &&
                        node.boundsInRoot.center in stop
                })
                panel.touch(MotionEvent.ACTION_DOWN, stop.center.x, stop.center.y)
                panel.touch(MotionEvent.ACTION_UP, stop.center.x, stop.center.y)
                panel.advance(40)
                assertEquals(0, stopped)
                click(R.string.action_cancel)
                panel.advance(40)
                assertTrue(find(R.string.overlay_pause).isNotEmpty())
                assertTrue(find(R.string.overlay_supplement_short).isNotEmpty())
                state = AgentOverlayState(AgentOverlayPhase.PAUSED, status = AgentOverlayStatus.Paused)
                panel.advance(40)
                assertTrue(find(R.string.overlay_resume).isNotEmpty())
                click(R.string.overlay_stop_task)
                panel.advance(40)
                assertEquals(0, stopped)
                panel.click(find(R.string.overlay_stop_task).single())
                assertEquals(1, stopped)
            } finally { close() }
        }
    }

    @Test
    @Config(qualifiers = "en-rUS-w250dp-h640dp-mdpi")
    fun largeTextKeepsSeparateStopAndMoreTargetsOnNarrowScreens() {
        with(Stage(island = false, fontScale = 2f)) {
            try {
                panel.advance(60)
                val stop = find(R.string.overlay_stop_task).single().boundsInRoot
                val more = find(R.string.action_more).single().boundsInRoot
                assertTrue(stop.left >= 0f && stop.right <= more.left && more.right <= panel.view.width)
                assertTrue(listOf(stop, more).all { it.width >= 44f && it.height >= 44f })
                for (id in listOf(R.string.overlay_pause, R.string.overlay_supplement_short)) {
                    val target = find(id).single().boundsInRoot
                    assertTrue(target.top >= stop.bottom && target.width >= 44f && target.height >= 44f)
                }
                assertTrue(panel.nodes().any { node ->
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text(R.string.action_stop) } &&
                        node.boundsInRoot.center in stop
                })
                click(R.string.overlay_stop_task)
                panel.advance(40)
                assertTrue(find(R.string.action_cancel).isNotEmpty())
                assertEquals(0, stopped)
            } finally { close() }
        }
    }

    /** 半路上又点回去：从当时的样子接着走，不先跳到头。 */
    @Test fun turningBackHalfwayContinuesFromThere() {
        for (island in listOf(false, true)) with(Stage(island)) {
            try {
                panel.advance(60)
                val main = bottom()
                click(R.string.action_more)
                panel.advance(7)
                val half = bottom()
                assertTrue("半路上：$half", half > main + 20f)
                click(R.string.action_back)
                panel.advance()
                assertEquals("接着走，不跳", half, bottom(), 26f)
                panel.advance(50)
                assertEquals(main, bottom(), 1f)
                assertTrue(find(R.string.overlay_supplement_short).isNotEmpty())
                assertTrue(find(R.string.action_stop).isEmpty())
            } finally { close() }
        }
    }

    /** 正在退场的那一页点不到：点停止的位置刚好盖着旧按钮时不会误触。 */
    @Test fun theLeavingPageTakesNoTouches() {
        with(Stage(island = false)) {
            try {
                panel.advance(60)
                click(R.string.action_more)
                panel.advance(60)
                val open = find(R.string.overlay_open_conversation_short).single().boundsInRoot.center
                panel.touch(MotionEvent.ACTION_DOWN, open.x, open.y)
                panel.touch(MotionEvent.ACTION_UP, open.x, open.y)
                panel.advance(1)
                assertEquals("平时点得到", 1, opened)
                panel.advance(60)
                click(R.string.action_more)
                panel.advance(60)
                click(R.string.action_stop)
                // 这时「打开对话」还没淡完，手指落在它原来的位置上。
                panel.touch(MotionEvent.ACTION_DOWN, open.x, open.y)
                panel.touch(MotionEvent.ACTION_UP, open.x, open.y)
                panel.advance(40)
                assertEquals("退场的按钮还能点", 1, opened)
                assertEquals(0, stopped)
                click(R.string.overlay_stop_task)
                panel.advance(40)
                assertEquals(1, stopped)
            } finally { close() }
        }
    }

    /** 开着菜单收起来：整张卡片原样缩回去，再点开时回到第一页。 */
    @Test fun closingWithTheMenuOpenDoesNotSwapPagesOnTheWay() {
        for (island in listOf(false, true)) with(Stage(island)) {
            try {
                panel.advance(60)
                click(R.string.action_more)
                panel.advance(60)
                expanded = false
                panel.advance(3)
                assertTrue("收到一半菜单就没了", find(R.string.action_stop).isNotEmpty())
                panel.advance(60)
                expanded = true
                panel.advance(60)
                assertTrue(find(R.string.overlay_supplement_short).isNotEmpty())
                assertTrue(find(R.string.action_stop).isEmpty())
            } finally { close() }
        }
    }

    /** 菜单里换任务：换过去就回到第一页，高度照样走过去。 */
    @Test fun pickingAnotherTaskReturnsToTheFirstPage() {
        with(Stage(island = true)) {
            try {
                panel.advance(60)
                click(R.string.action_more)
                panel.advance(60)
                panel.click(panel.nodes().first { node -> node.config.getOrNull(SemanticsProperties.Selected) == false })
                assertEquals("b", selected)
                follow("island/pick", to = false)
                assertTrue(find(R.string.overlay_supplement_short).isNotEmpty())
            } finally { close() }
        }
    }

    @Test fun reducedMotionGoesStraightThere() {
        for (island in listOf(false, true)) with(Stage(island, reduce = true)) {
            try {
                panel.advance(30)
                val main = bottom()
                click(R.string.action_more)
                panel.advance(2)
                val now = bottom()
                assertTrue(now > main + 40f)
                panel.advance(30)
                assertEquals(now, bottom(), 0.5f)
                assertFalse(find(R.string.action_stop).isEmpty())
            } finally { close() }
        }
    }
}
