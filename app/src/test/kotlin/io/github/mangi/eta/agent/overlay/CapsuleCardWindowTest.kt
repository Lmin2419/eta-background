package io.github.mangi.eta.agent.overlay

import android.app.Application
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.components.flushMainLooperAfterTest
import java.lang.reflect.Proxy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 卓易通里窗口一改大小就闪过一个大框（2026-12-26 真机反馈），所以点开时另盖一个窗口。
 * 这里把两个窗口按真实的大小和先后叠起来逐帧画：谁也没改过大小，盖上和拿走的那一刻画面不变。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h500dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapsuleCardWindowTest {
    private class Win(val view: View, val params: WindowManager.LayoutParams, val size: IntSize, val content: @Composable () -> Unit)

    private val windows = mutableStateListOf<Win>()
    private val bodies = HashMap<View, @Composable () -> Unit>()
    private var updates = 0
    private val opened = mutableListOf<String?>()
    private lateinit var panel: Stage3TestPanel
    private lateinit var capsule: DesktopCapsuleWindow
    private val hole = CameraHole.behindHarmonyBar(IntSize(822, 1000), BAR)
    private val plan = IslandPlan.of(hole, 822, 2f, BAR, covered = true)!!

    @Before fun setUp() { HarmonyContainer.forTest = true }
    @After fun tearDown() {
        HarmonyContainer.forTest = null
        if (::panel.isInitialized) panel.close() else flushMainLooperAfterTest()
    }

    private fun show(island: Boolean = true) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().get()
        val manager = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(WindowManager::class.java)) { _, method, args ->
            when (method.name) {
                "addView" -> { val lp = args[1] as WindowManager.LayoutParams
                    windows += Win(args[0] as View, lp, IntSize(lp.width, lp.height), bodies.getValue(args[0] as View)); null }
                "updateViewLayout" -> { updates++; null }
                "removeView" -> { windows.removeAll { it.view === args[0] }; null }
                else -> error("unexpected ${method.name}")
            }
        } as WindowManager
        val place = if (island) CapsulePlacement(plan, 0, plan.top) else CapsulePlacement(null, 0, BAR)
        capsule = DesktopCapsuleWindow(activity, manager, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            createView = { context, body -> View(context).also { bodies[it] = body } }, placement = { place }, onOpen = { opened += it })
        capsule.update(listOf(DesktopCapsuleTask("s", "整理发票")))
        panel = Stage3TestPanel(activity, dark = true, reduceMotion = false) {
            Box(Modifier.fillMaxSize().background(Color(0xFF8FA9C9))) {
                for (window in windows) key(window) {
                    Box(Modifier.layout { measurable, constraints ->
                        val placed = measurable.measure(Constraints.fixed(window.size.width, window.size.height))
                        layout(constraints.maxWidth, constraints.maxHeight) { placed.place(411 - window.size.width / 2, window.params.y) }
                    }.clipToBounds(), propagateMinConstraints = true) { window.content() }
                }
            }
        }
        panel.advance(200)
    }

    /** 圆环在这个点的左上方。 */
    private var ring = IntSize(411 - plan.gap / 2, plan.top + plan.band)

    private fun picture(): Bitmap = panel.bitmap().also(panel::draw)

    /** 两张图里差得明显的点有多少。圆环一直在转，那一小块不比；两层叠着时圆角边上那一圈会略深一点，不算。 */
    private fun differs(before: Bitmap, after: Bitmap): Int {
        var count = 0
        for (y in 0 until before.height) for (x in 0 until before.width) {
            if (x < ring.width && y < ring.height) continue
            val a = before.getPixel(x, y); val b = after.getPixel(x, y)
            if (kotlin.math.abs(android.graphics.Color.red(a) - android.graphics.Color.red(b)) > 48) count++
        }
        return count
    }

    /** 画面里黑色那块有多宽、最低到哪。 */
    private fun black(image: Bitmap): IntSize {
        var left = image.width; var right = 0; var bottom = 0
        for (y in 0 until image.height step 2) for (x in 0 until image.width step 2)
            if (android.graphics.Color.blue(image.getPixel(x, y)) < 60) { left = minOf(left, x); right = maxOf(right, x); bottom = y }
        return IntSize(right - left, bottom)
    }

    private fun toggle() = panel.nodes().last { n -> n.layoutInfo.isPlaced &&
        n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { "电脑" in it } }.config[SemanticsActions.OnClick].action!!.invoke()
    private fun text(label: String) = panel.nodes().firstOrNull { n -> n.layoutInfo.isPlaced &&
        n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } }

    @Test fun openingAndClosingNeverResizesAWindowAndNeverFlashes() {
        show()
        assertEquals(1, windows.size)
        val rest = picture()
        val restBlack = black(rest)
        toggle()
        assertEquals("点开时多一个窗口", 2, windows.size)
        assertTrue("盖上去的装得下整张卡片", windows[1].size.height > plan.dropTop + 200)
        panel.advance()
        assertTrue("刚盖上去时画面不变：差 ${differs(rest, picture())} 个点", differs(rest, picture()) < 20)

        val shapes = (1..70).map { frame ->
            panel.advance()
            if (frame in listOf(3, 6, 12, 70)) panel.capture("split-open-${frame.toString().padStart(3, '0')}")
            black(picture())
        }
        val full = shapes.last()
        assertTrue("张开了：$full", full.width > plan.cardWidth * 0.9f && full.height > restBlack.height + 150)
        for ((frame, shape) in shapes.withIndex()) {
            assertTrue("第 $frame 帧比张开后还大：$shape，张开后 $full", shape.width <= full.width + 16 && shape.height <= full.height + 16)
            if (frame > 0) assertTrue("第 $frame 帧往回缩了：${shapes[frame - 1]} → $shape", shape.height >= shapes[frame - 1].height - 16)
        }

        toggle()
        var last = picture()
        var gone = -1
        for (frame in 1..90) {
            panel.advance()
            val now = picture()
            if (gone < 0 && windows.size == 1) {
                gone = frame
                assertTrue("拿走卡片时画面不变：差 ${differs(last, now)} 个点", differs(last, now) < 20)
            }
            val shape = black(now)
            assertTrue("收起第 $frame 帧又变大了：$shape", shape.height <= black(last).height + 16 && shape.width <= black(last).width + 16)
            if (frame in listOf(3, 6, 9, 90)) panel.capture("split-close-${frame.toString().padStart(3, '0')}")
            last = now
        }
        assertTrue("收完就拿走：第 $gone 帧", gone in 5..60)
        assertTrue("回到原来的样子：差 ${differs(rest, last)} 个点", differs(rest, last) < 20)
        assertEquals("从头到尾没有改过窗口大小", 0, updates)
    }

    /** 状态栏下面的药丸也一样，不改窗口大小。 */
    @Test fun thePillBelowTheStatusBarDoesTheSame() {
        show(island = false)
        val pill = panel.nodes().first { it.config.getOrNull(SemanticsProperties.TestTag) == DESKTOP_CAPSULE_TAG }.boundsInRoot
        ring = IntSize((pill.left + 2 * (CapsuleMetrics.RING_INSET_DP + CapsuleMetrics.RING_DP + 2)).toInt(), pill.bottom.toInt())
        val rest = picture()
        toggle(); panel.advance()
        assertEquals(2, windows.size)
        panel.advance(70)
        assertTrue(text("打开电脑会话列表") != null)
        toggle(); panel.advance(90)
        assertEquals(1, windows.size)
        assertEquals(0, updates)
        assertTrue("回到原来的样子：差 ${differs(rest, picture())} 个点", differs(rest, picture()) < 20)
    }

    /** 手指点在那句话上张开；点卡片里的按钮有用；点卡片外面收起，点卡片里的空白不收。 */
    @Test fun realTouchesReachTheRightWindow() {
        show()
        val at = plan.top + plan.dropTop + 34f
        val down = SystemClock.uptimeMillis()
        panel.touch(MotionEvent.ACTION_DOWN, 411f, at, down); panel.advance(4)
        assertEquals("手指按着时什么都不动", 1, windows.size)
        panel.touch(MotionEvent.ACTION_UP, 411f, at, down); panel.advance(70)
        assertEquals(2, windows.size)
        panel.click(text("打开这个会话")!!); panel.advance(90)
        assertEquals(listOf<String?>("s"), opened)
        assertEquals("打开会话以后卡片收走", 1, windows.size)

        toggle(); panel.advance(70)
        fun press(x: Float, y: Float) = windows[1].view.dispatchTouchEvent(MotionEvent.obtain(0, SystemClock.uptimeMillis(), MotionEvent.ACTION_DOWN, x, y, 0))
        press(windows[1].size.width / 2f, plan.dropTop + 20f); panel.advance(60)
        assertEquals("点在卡片的空白处不收", 2, windows.size)
        press(windows[1].size.width / 2f, windows[1].size.height - 4f); panel.advance(90)
        assertEquals("点在下面透明的地方就收起", 1, windows.size)
        assertEquals(0, updates)
    }

    @Test fun changingYourMindBeforeItOpensLeavesNothingBehind() {
        show()
        toggle()
        // 下面那个窗口听到「点在外面」，不该把刚点开的收掉。
        windows[0].view.dispatchTouchEvent(MotionEvent.obtain(0, SystemClock.uptimeMillis(), MotionEvent.ACTION_OUTSIDE, 0f, 0f, 0))
        panel.advance(3)
        assertEquals(2, windows.size)
        windows[1].view.dispatchTouchEvent(MotionEvent.obtain(0, SystemClock.uptimeMillis(), MotionEvent.ACTION_OUTSIDE, 0f, 0f, 0))
        panel.advance(90)
        assertEquals(1, windows.size)
        toggle(); windows[1].view.dispatchTouchEvent(MotionEvent.obtain(0, SystemClock.uptimeMillis(), MotionEvent.ACTION_OUTSIDE, 0f, 0f, 0))
        panel.advance(90)
        assertEquals("还没张开就不要了，也要拿走", 1, windows.size)
        toggle(); panel.advance(30); capsule.update(emptyList()); panel.advance(2)
        assertEquals("任务没了，两个窗口都收掉", 0, windows.size)
    }

    private companion object { const val BAR = 96 }
}
