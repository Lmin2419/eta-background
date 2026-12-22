package io.github.mangi.eta.agent.overlay

import android.app.Application
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.components.flushMainLooperAfterTest
import java.lang.reflect.Proxy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.yukonga.miuix.kmp.basic.Text

/**
 * 灵动岛逐帧（2026122206）：按窗口的真实大小裁切着画，再把摄像头盖上去，看字有没有被挡、窗口有没有切到岛。
 * 截图在 build/reports/eta-stage3/island-*.png。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h500dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TaskIslandTest {
    private val window = mutableStateOf(IntSize.Zero)
    private val content = mutableStateOf<(@Composable () -> Unit)?>(null)
    private var plan = IslandPlan.of(CameraHole(411, 48, 52, 52), 822, 2f, BAR)!!
    private var hole = CameraHole(411, 48, 52, 52)
    private lateinit var panel: Stage3TestPanel
    private var resizes = 0
    private var params: WindowManager.LayoutParams? = null
    /** 界面报上来的触摸范围。 */
    private val touch = mutableStateOf<List<androidx.compose.ui.unit.IntRect>>(emptyList())
    private companion object { const val BAR = 96 }

    @After fun tearDown() { if (::panel.isInitialized) panel.close() else flushMainLooperAfterTest() }

    private fun stage(fontScale: Float = 1f) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().get()
        panel = Stage3TestPanel(activity, fontScale = fontScale, reduceMotion = false) {
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF8FA9C9), Color(0xFFA7C7B8))))) {
                Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 24.dp, vertical = 14.dp)) {
                    Text("12:38", color = Color.White); Box(Modifier.weight(1f)); Text("5G 91", color = Color.White)
                }
                // 和系统摆窗口一样：中线固定，按窗口大小裁切。
                Box(Modifier.layout { measurable, constraints ->
                    val size = window.value
                    val placed = measurable.measure(Constraints.fixed(size.width, size.height))
                    layout(constraints.maxWidth, constraints.maxHeight) { placed.place(plan.windowCenterX - size.width / 2, plan.top) }
                }.clipToBounds()) { content.value?.invoke() }
                Canvas(Modifier.fillMaxSize()) {
                    drawCircle(Color(0xFF3A3A44), hole.width / 2f, Offset(hole.centerX.toFloat(), hole.centerY.toFloat()))
                }
            }
        }
    }

    private fun island(tag: String): Rect = panel.nodes().first { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
        .layoutInfo.coordinates.boundsInRoot()

    private fun drop(): Rect? = panel.nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == ISLAND_DROP_TAG }
        ?.takeIf { it.layoutInfo.isPlaced && it.layoutInfo.width > 0 }?.let(::whole)
    private fun whole(node: androidx.compose.ui.semantics.SemanticsNode) = node.layoutInfo.coordinates.let { at ->
        val clipped = at.boundsInRoot()
        assertEquals("被窗口切掉了一块", at.size.width.toFloat(), clipped.width, 1f)
        assertEquals("被窗口切掉了一块", at.size.height.toFloat(), clipped.height, 1f)
        clipped
    }

    /** 每一帧都要成立：岛包住摄像头、什么都没被窗口切掉、看得见的字不压在摄像头上、状态栏里除了小岛没有别的。 */
    private fun check(tag: String, at: String) {
        val box = runCatching { whole(panel.nodes().first { it.config.getOrNull(SemanticsProperties.TestTag) == tag }) }.getOrElse { throw AssertionError("$at ${it.message}", it) }
        val camera = Rect(hole.centerX - hole.width / 2f, hole.centerY - hole.height / 2f, hole.centerX + hole.width / 2f, hole.centerY + hole.height / 2f)
        assertTrue("$at 岛要包住摄像头：$box", box.left <= camera.left && box.right >= camera.right && box.top <= camera.top && box.bottom >= camera.bottom)
        assertEquals("$at 左右对称", camera.center.x, box.center.x, 1f)
        assertTrue("$at 不碰时间和图标：$box", box.width <= 140 * 2f)
        val drop = runCatching { drop() }.getOrElse { throw AssertionError("$at 那一滴 ${it.message}", it) }
        if (drop != null && drop.top < BAR - 8) assertTrue("$at 还在状态栏里就张开了：$drop，岛 $box", drop.left >= box.left - 1 && drop.right <= box.right + 1)
        for (text in panel.nodes().filter { it.config.getOrNull(SemanticsProperties.Text) != null }) {
            if (!text.layoutInfo.isPlaced) continue
            val bounds = text.boundsInRoot
            // 滴下来的字越过状态栏之前是透明的。
            if (drop != null && drop.top < BAR - 8 && !text.config[SemanticsProperties.Text].first().text.matches(Regex("\\d+(/\\d+)?"))) continue
            if (bounds.width <= 0f || bounds.top > box.bottom || bounds.left > box.right || bounds.right < box.left) continue
            assertTrue("$at 「${text.config[SemanticsProperties.Text].first().text}」压在摄像头上：$bounds", !bounds.deflate(1f).overlaps(camera))
        }
    }

    private fun walk(tag: String, phase: String, frames: Int, shots: List<Int>) {
        for (frame in 1..frames) {
            panel.advance()
            check(tag, "$phase 第 $frame 帧")
            if (frame in shots) panel.capture("island-$phase-${frame.toString().padStart(3, '0')}")
        }
    }

    private val state = mutableStateOf(AgentOverlayState.Initial)
    private val open = mutableStateOf(false)
    private val fullscreen = mutableStateOf(false)
    private val tasks = listOf(OverlayTaskItem("a", "帮我点一杯冰拿铁送到公司"))

    private fun phone(fontScale: Float = 1f, startOpen: Boolean = false) {
        var cardHeight = 0
        val context = RuntimeEnvironment.getApplication()
        RuntimeEnvironment.setFontScale(fontScale)
        open.value = startOpen
        val frame = CapsuleFrame(size = { level ->
            plan.windowSize(context, level, state.value.islandCopy(context.resources, 1, tasks[0].title), if (cardHeight > 0) cardHeight else (440 * 2 * fontScale).toInt())
        }) { window.value = it; resizes++ }
        window.value = frame.start(open.value)
        content.value = {
            AgentOverlayCapsule(state.value, open.value, false, { if (!open.value) { cardHeight = 0; frame.open() }; open.value = !open.value },
                { if (!open.value) frame.settled() }, {}, {}, {}, {}, {}, tasks = tasks, selectedTaskId = "a",
                onExpandedHeight = { cardHeight = it; if (open.value) frame.fit() }, island = plan, onIslandLine = frame::line, onIslandTouchable = { touch.value = it }, onCalibrate = {},
                fullscreen = fullscreen.value, onTucked = { hidden -> if (hidden) open.value = false; frame.tuck(hidden) })
        }
        stage(fontScale)
    }

    private fun toggle() = panel.nodes().first { n -> n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { "展开控制" in it } }
        .config[SemanticsActions.OnClick].action!!.invoke()

    @Test fun growsOutOfTheCameraDropsOneLineOpensAndClosesBelowTheStatusBar() {
        phone()
        walk(TASK_CAPSULE_TAG, "a-birth", 60, listOf(2, 6, 12, 20, 22, 25, 60))
        assertTrue("新任务说一句", drop() != null)
        walk(TASK_CAPSULE_TAG, "b-rest", 200, listOf(200))
        val rest = island(TASK_CAPSULE_TAG)
        assertEquals("说完收回去", null, drop())
        assertEquals("窗口也收回去", rest.height, window.value.height.toFloat(), 5f)
        state.value = state.value.copy(plan = io.github.mangi.eta.agent.tool.PlanTool.Progress(2, 5, "把常点的那杯加进购物车"))
        walk(TASK_CAPSULE_TAG, "c-step", 40, listOf(3, 6, 9, 40))
        assertTrue("换了一步再说一句", drop()!!.top >= BAR)
        toggle()
        walk(TASK_CAPSULE_TAG, "d-open", 80, listOf(3, 6, 10, 80))
        val card = drop()!!
        assertEquals("岛不动", island(TASK_CAPSULE_TAG).top, rest.top, 0.5f)
        assertTrue("卡片在状态栏下面", card.top >= BAR)
        assertEquals("窗口收紧到卡片", card.bottom - rest.top, window.value.height.toFloat(), 2 * IslandPlan.SLACK_DP + 2f)
        assertEquals("接触摸的只有岛和卡片", 2, touch.value.size)
        toggle()
        walk(TASK_CAPSULE_TAG, "e-close", 90, listOf(4, 8, 12, 90))
        assertEquals("收起后不重说一遍", null, drop())
        assertEquals(rest.height, window.value.height.toFloat(), 5f)
        assertEquals("收起后只有岛接触摸", 1, touch.value.size)
        toggle()
        walk(TASK_CAPSULE_TAG, "f-open", 80, listOf(2, 3, 4, 5, 6, 7, 9, 12))
    }

    /** 2026-12-22 真机：卡片开着时窗口被拆掉重建，整张卡片塞进收起那么大的窗口，剩一个白方框。 */
    @Test fun aWindowRebuiltWhileOpenIsBigEnoughForTheCard() {
        phone(startOpen = true)
        walk(TASK_CAPSULE_TAG, "rebuilt", 40, listOf(40))
        assertTrue(drop()!!.height > plan.band * 3)
    }

    @Test fun waitingForYouStaysOnScreenAndCanBeTapped() {
        state.value = AgentOverlayState.Initial.copy(status = AgentOverlayStatus.ContinuationUnavailable)
        phone()
        walk(TASK_CAPSULE_TAG, "attention", 300, listOf(300))
        assertTrue("一直留着", drop() != null)
        assertEquals("这句话能点", 2, touch.value.size)
    }

    /** 2026-12-22 用户要求：应用全屏时收起来。缩回摄像头里、窗口只剩一像素、不接触摸；退出全屏再长出来，不重说那句话。 */
    @Test fun fullscreenTucksTheIslandIntoTheCamera() {
        phone()
        walk(TASK_CAPSULE_TAG, "full-before", 200, emptyList())
        toggle(); walk(TASK_CAPSULE_TAG, "full-open", 60, emptyList())
        fullscreen.value = true
        for (frame in 1..90) { panel.advance(); if (frame in listOf(4, 10, 90)) panel.capture("island-fullscreen-${frame.toString().padStart(3, '0')}") }
        assertEquals("卡片也合上", false, open.value)
        assertEquals("窗口只剩一条线", 1, window.value.height)
        assertTrue("什么都不接触摸", touch.value.isEmpty())
        assertTrue("读屏也看不到", panel.nodes().none { it.config.getOrNull(SemanticsProperties.TestTag) == TASK_CAPSULE_TAG })
        state.value = state.value.copy(plan = io.github.mangi.eta.agent.tool.PlanTool.Progress(3, 5, "选好了送到公司"))
        panel.advance(40)
        assertEquals("全屏时不冒字", 1, window.value.height)
        fullscreen.value = false
        panel.advance(3)
        walk(TASK_CAPSULE_TAG, "full-back", 60, listOf(60))
        assertEquals("不补说全屏时错过的那句", null, drop())
        assertTrue(window.value.height >= plan.band)
        assertEquals(1, touch.value.size)
    }

    @Test fun largeTextStillClearsTheCamera() {
        phone(fontScale = 1.6f)
        walk(TASK_CAPSULE_TAG, "large", 60, listOf(60))
        toggle(); walk(TASK_CAPSULE_TAG, "large-open", 60, listOf(60))
    }

    @Test fun aCameraOnTheRightHandSideWorksToo() {
        hole = CameraHole(610, 48, 52, 52)
        plan = IslandPlan.of(hole, 822, 2f, BAR)!!
        phone()
        walk(TASK_CAPSULE_TAG, "right", 60, listOf(60))
        toggle(); walk(TASK_CAPSULE_TAG, "right-open", 60, listOf(60))
    }

    @Test fun desktopTasksUseTheSameIsland() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().get()
        var removed = 0
        var place = CapsulePlacement(plan, 0, plan.top)
        val manager = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(WindowManager::class.java)) { _, method, args ->
            fun size() = (args[1] as ViewGroup.LayoutParams).let { IntSize(it.width, it.height) }
            when (method.name) {
                "addView" -> { params = args[1] as WindowManager.LayoutParams; window.value = size(); null }
                "updateViewLayout" -> { window.value = size(); null }
                "removeView" -> { removed++; content.value = null; null }
                else -> error("unexpected ${method.name}")
            }
        } as WindowManager
        val capsule = DesktopCapsuleWindow(activity, manager, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            createView = { context, body -> content.value = body; View(context) }, placement = { place }, onCalibrate = {}, onOpen = {})
        capsule.update(listOf(DesktopCapsuleTask("s", "本机部署 ORCA")))
        assertEquals("盖在状态栏上", plan.top, params!!.y)
        assertTrue(params!!.flags and WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS != 0)
        stage()
        walk(DESKTOP_CAPSULE_TAG, "pc", 60, listOf(60))
        walk(DESKTOP_CAPSULE_TAG, "pc-rest", 200, listOf(200))
        toggle(); walk(DESKTOP_CAPSULE_TAG, "pc-open", 60, listOf(60))
        assertEquals("窗口收紧到卡片", drop()!!.bottom - plan.top, window.value.height.toFloat(), 2 * IslandPlan.SLACK_DP + 2f)
        // 屏幕没变：不重建；变了：换个地方重新画，而且从收起的样子开始。
        capsule.refit(); assertEquals(0, removed)
        place = CapsulePlacement(plan.copy(top = plan.top + 4), 0, plan.top + 4)
        capsule.refit(); assertEquals(1, removed)
        assertTrue("重建后窗口是收起那么大", window.value.height < plan.band * 1.5f)
        capsule.update(emptyList()); assertEquals(2, removed)
    }
}
