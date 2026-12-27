package io.github.mangi.eta.agent.overlay

import android.app.Application
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.IntSize
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.components.flushMainLooperAfterTest
import java.lang.reflect.Proxy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 2026122203：电脑胶囊展开时卡顿、字有重影，因为窗口跟着动画一帧帧变大。
 * 这里逐帧走一遍，钉住「展开、收起各只改一次窗口」「列表在屏幕上不挪」「窗口装得下、不多占」。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DesktopCapsuleWindowTest {
    private val content = mutableStateOf<(@Composable () -> Unit)?>(null)
    private val windowSize = mutableStateOf(IntSize.Zero)
    private var resizes = 0
    private var removed = 0
    private lateinit var overlay: View
    private lateinit var panel: Stage3TestPanel
    private lateinit var window: DesktopCapsuleWindow
    private val opened = mutableListOf<String?>()

    @After fun tearDown() { if (::panel.isInitialized) panel.close() else flushMainLooperAfterTest() }

    private fun show(count: Int, fontScale: Float = 1f, hide: ((List<String>) -> Unit)? = null) {
        RuntimeEnvironment.setFontScale(fontScale)
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().get()
        val manager = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(WindowManager::class.java)) { _, method, args ->
            fun size(): IntSize = (args[1] as ViewGroup.LayoutParams).let { IntSize(it.width, it.height) }
            when (method.name) {
                "addView" -> {
                    // 系统的移动动画开着时，收起会先挪旧画面再换新画面，闪一下大的（2026-12-22 真机反馈）。
                    org.junit.Assert.assertFalse((args[1] as WindowManager.LayoutParams).canPlayMoveAnimation())
                    windowSize.value = size(); null
                }
                "updateViewLayout" -> { resizes++; windowSize.value = size(); null }
                "removeView" -> { removed++; content.value = null; null }
                "getCurrentWindowMetrics" -> activity.windowManager.currentWindowMetrics
                else -> error("unexpected ${method.name}")
            }
        } as WindowManager
        window = DesktopCapsuleWindow(activity, manager, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            createView = { context, body -> content.value = body; View(context).also { overlay = it } }, onHide = hide, onOpen = { opened += it })
        window.update(tasks(count))
        panel = Stage3TestPanel(activity, dark = true, fontScale = fontScale, reduceMotion = false) {
            val density = LocalDensity.current
            Box(Modifier, contentAlignment = Alignment.TopCenter) {
                Box(with(density) { Modifier.requiredSize(windowSize.value.width.toDp(), windowSize.value.height.toDp()) }) { content.value?.invoke() }
            }
        }
        panel.advance(60)
    }

    private fun tasks(count: Int) = List(count) { DesktopCapsuleTask("s$it", "第 ${it + 1} 个电脑任务") }
    private fun node(text: String): SemanticsNode? =
        panel.nodes().firstOrNull { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } }
    private fun capsule(): Rect = panel.nodes().first { it.config.getOrNull(SemanticsProperties.TestTag) == DESKTOP_CAPSULE_TAG }
        .layoutInfo.coordinates.let { c -> c.boundsInRoot() }
    private fun toggle() {
        val header = panel.nodes().first { n ->
            n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { "电脑" in it } }
        header.config[androidx.compose.ui.semantics.SemanticsActions.OnClick].action!!.invoke()
    }

    @Test fun opensAndClosesWithOneWindowChangeEachAndTheListNeverMoves() {
        show(2)
        val collapsed = windowSize.value
        assertEquals(0, resizes)
        toggle()
        val open = windowSize.value
        assertEquals("放大一次就够", 1, resizes)
        assertTrue(open.height > collapsed.height && open.width > collapsed.width)

        val heights = mutableListOf<Float>()
        val rows = mutableSetOf<Pair<Float, Float>>()
        repeat(60) {
            panel.advance()
            heights += capsule().height
            node(OPEN_ALL)?.let { rows += it.positionInRoot.x to it.positionInRoot.y }
            assertEquals("动画途中窗口不能再变", 1, resizes)
        }
        assertTrue("要有中间过程，不是一下子跳开：${heights.toSet().size}", heights.toSet().size > 6)
        assertEquals("高度只增不减", heights.sorted(), heights)
        assertEquals("列表的字在屏幕上不挪：$rows", 1, rows.size)

        toggle()
        var settledAt = -1
        repeat(90) { frame ->
            panel.advance()
            if (settledAt < 0 && resizes == 2) settledAt = frame
        }
        assertTrue("收起的动画走完才缩回去：第 $settledAt 帧", settledAt > 6)
        assertEquals(2, resizes)
        assertEquals(collapsed, windowSize.value)
        assertEquals("收起后列表不留在读屏里", null, node(OPEN_ALL))
    }

    @Test fun changingYourMindHalfwayStillEndsCollapsed() {
        show(1)
        val collapsed = windowSize.value
        toggle(); panel.advance(5)
        toggle(); panel.advance(4)
        toggle(); panel.advance(3)
        assertEquals("半路来回点，窗口一直是展开档", 1, resizes)
        overlay.dispatchTouchEvent(MotionEvent.obtain(0, SystemClock.uptimeMillis(), MotionEvent.ACTION_OUTSIDE, 0f, 0f, 0))
        panel.advance(90)
        assertEquals(collapsed, windowSize.value)
        assertEquals(2, resizes)
    }

    @Test fun moreHidesExactlyTheRunningTasksWithoutOpeningTheList() {
        var hidden: List<String> = emptyList()
        show(2, 2f) { hidden = it }
        toggle()
        panel.advance(60)
        panel.click(panel.nodes().first {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { label -> "更多" in label }
        })
        panel.advance(60)
        panel.click(checkNotNull(node("先藏起来")))
        panel.advance(60)
        assertEquals(listOf("s0", "s1"), hidden)
        assertTrue(opened.isEmpty())
    }

    @Test fun oneTaskDoesNotRepeatItsTitleAndEveryRowOpensTheRightPlace() {
        show(1)
        toggle(); panel.advance(60)
        assertEquals("标题只在上面那一行", 1, panel.nodes().count { n ->
            n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "第 1 个电脑任务" } })
        panel.click(node("打开这个会话")!!); panel.advance(90)
        toggle(); panel.advance(60)
        panel.click(node(OPEN_ALL)!!)
        assertEquals(listOf("s0", null), opened)
    }

    @Test fun theWindowFollowsTheTaskListAndGoesAwayWhenEmpty() {
        show(1)
        toggle(); panel.advance(60)
        val one = windowSize.value.height
        window.update(tasks(3)); panel.advance(5)
        assertTrue(windowSize.value.height > one)
        assertTrue(window.showing)
        window.update(emptyList())
        assertFalse(window.showing)
        assertEquals(1, removed)
    }

    @Test fun theWindowFitsItsContentAtNormalSize() = fits(1f)
    @Test fun theWindowFitsItsContentAtLargeSize() = fits(1.3f)
    @Test fun theWindowFitsItsContentAtDoubleSize() = fits(2f)

    private fun fits(fontScale: Float) {
        show(1, fontScale)
        val margin = (CapsuleMetrics.MARGIN_TOP_DP + CapsuleMetrics.MARGIN_BOTTOM_DP) * 2 // xhdpi
        fun check(what: String) {
            val spare = windowSize.value.height - margin - capsule().height
            assertTrue("$what @ $fontScale：窗口比内容多 $spare px", spare in 0f..12f)
        }
        check("收起")
        toggle(); panel.advance(60)
        for (count in listOf(1, 2, 4, 7)) {
            window.update(tasks(count)); panel.advance(10)
            check("展开 $count 个")
        }
    }

    private companion object { const val OPEN_ALL = "打开电脑会话列表" }
}
