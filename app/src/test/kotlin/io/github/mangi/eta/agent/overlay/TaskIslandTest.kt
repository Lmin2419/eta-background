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
    /** 窗口先后有过的大小。 */
    private val sizes = mutableListOf<IntSize>()
    private var press: () -> Unit = {}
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
                // 和系统摆窗口一样：中线固定，按窗口大小裁切，而且里面的内容被要求正好撑满窗口（propagateMinConstraints）。
                // 少了后一条，2026122208 在真机上一按就掉到窗口中间，这里却看不出来。
                Box(Modifier.layout { measurable, constraints ->
                    val size = window.value
                    val placed = measurable.measure(Constraints.fixed(size.width, size.height))
                    layout(constraints.maxWidth, constraints.maxHeight) { placed.place(plan.windowCenterX - size.width / 2, plan.top) }
                }.clipToBounds(), propagateMinConstraints = true) { content.value?.invoke() }
                Canvas(Modifier.fillMaxSize()) {
                    drawCircle(Color(0xFF3A3A44), hole.width / 2f, Offset(hole.centerX.toFloat(), hole.centerY.toFloat()))
                }
            }
        }
    }

    /** 这一帧画出来的样子。两种胶囊同时只有一个在屏幕上。 */
    private fun drawn(): IslandShape? = panel.nodes().firstNotNullOfOrNull { it.config.getOrNull(IslandShapeKey) }?.invoke()
    private fun island(): Rect = whole(drawn()!!.island)
    private fun drop(): Rect? = drawn()?.drop?.let(::whole)

    /** 换成屏幕上的位置，顺便看窗口有没有切掉一块。 */
    private fun whole(shape: Rect): Rect {
        val at = shape.translate(plan.windowCenterX.toFloat(), plan.top.toFloat())
        val size = window.value
        assertTrue("被窗口切掉了一块：$at，窗口 $size", at.left >= plan.windowCenterX - size.width / 2 - 0.5f &&
            at.right <= plan.windowCenterX + size.width / 2 + 0.5f && at.bottom <= plan.top + size.height + 0.5f)
        return at
    }

    /** 每一帧都要成立：岛包住摄像头、什么都没被窗口切掉、看得见的字不压在摄像头上、状态栏里除了小岛没有别的。 */
    private fun check(tag: String, at: String) {
        val box = runCatching { assertTrue("岛不见了", panel.nodes().any { it.config.getOrNull(SemanticsProperties.TestTag) == tag }); island() }.getOrElse { throw AssertionError("$at ${it.message}", it) }
        if (!plan.covered) assertTrue("$at 安卓岛任何一帧都没有短话", panel.nodes().none {
            it.config.getOrNull(SemanticsProperties.TestTag) == ISLAND_DROP_TAG
        })
        val camera = Rect(hole.centerX - hole.width / 2f, hole.centerY - hole.height / 2f, hole.centerX + hole.width / 2f, hole.centerY + hole.height / 2f)
        assertTrue("$at 岛要包住摄像头：$box", box.left <= camera.left && box.right >= camera.right && box.top <= camera.top && box.bottom >= camera.bottom)
        assertEquals("$at 左右对称", camera.center.x, box.center.x, 1f)
        panel.nodes().first { it.config.getOrNull(SemanticsProperties.TestTag) == tag }.takeIf { it.layoutInfo.isPlaced }?.let {
            assertEquals("$at 岛真正所在的位置", box.top, it.positionInRoot.y, 1f)
        }
        assertTrue("$at 不碰时间和图标：$box", box.width <= 140 * 2f)
        val drop = runCatching { drop() }.getOrElse { throw AssertionError("$at 那一滴 ${it.message}", it) }
        if (drop != null && drop.top < BAR - 8) assertTrue("$at 还在状态栏里就张开了：$drop，岛 $box", drop.left >= box.left - 1 && drop.right <= box.right + 1)
        for (text in panel.nodes().filter { it.config.getOrNull(SemanticsProperties.Text) != null }) {
            if (!text.layoutInfo.isPlaced) continue
            // 那句话和卡片里的字都裁在长出来的那一块里面，露在外面的才算看得见。
            val inside = !text.config[SemanticsProperties.Text].first().text.matches(Regex("\\d+(/\\d+)?"))
            val bounds = text.boundsInRoot.let { if (drop != null && inside) it.intersect(drop) else it }
            // 滴下来的字越过状态栏之前是透明的。
            if (drop != null && drop.top < BAR - 8 && !text.config[SemanticsProperties.Text].first().text.matches(Regex("\\d+(/\\d+)?"))) continue
            if (bounds.width <= 0f || bounds.height <= 0f || bounds.top > box.bottom || bounds.left > box.right || bounds.right < box.left) continue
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

    /** 卡片里的停止键。没摆上去的不算：读屏和手指都碰不到它。 */
    private fun stop() = panel.nodes().firstOrNull { n -> n.layoutInfo.isPlaced &&
        n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { "停止" in it } }

    private val state = mutableStateOf(AgentOverlayState.Initial)
    private val open = mutableStateOf(false)
    /** 从卡片里发出去的话。 */
    private val sent = mutableListOf<String>()
    private var openedChat = 0
    private val fullscreen = mutableStateOf(false)
    private val tasks = listOf(OverlayTaskItem("a", "帮我点一杯冰拿铁送到公司"))

    private fun phone(fontScale: Float = 1f, startOpen: Boolean = false) {
        var cardHeight = 0
        val context = RuntimeEnvironment.getApplication()
        RuntimeEnvironment.setFontScale(fontScale)
        open.value = startOpen
        val frame = CapsuleFrame(size = { level ->
            plan.windowSize(context, level, maxOf(cardHeight, plan.dropTop + (320 * 2 * fontScale).toInt()))
        }) { sizes += it; window.value = it }
        window.value = frame.start(open.value)
        sizes += window.value
        press = frame::prime
        content.value = {
            AgentOverlayCapsule(state.value, open.value, false, { if (!open.value) frame.open(); open.value = !open.value },
                { if (!open.value) frame.settled() }, {}, {}, {}, {}, { sent += it }, tasks = tasks, selectedTaskId = "a",
                onOpenConversation = { openedChat++ },
                onExpandedHeight = { cardHeight = it; if (open.value) frame.fit() }, island = plan, onIslandLine = frame::line, onIslandPress = { if (!plan.covered) frame.prime() }, onIslandTouchable = { touch.value = it }, onCalibrate = {},
                fullscreen = fullscreen.value, onTucked = { hidden -> if (hidden) open.value = false; frame.tuck(hidden) })
        }
        stage(fontScale)
    }

    private fun toggle() = panel.nodes().first { n -> n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { "展开控制" in it } }
        .config[SemanticsActions.OnClick].action!!.invoke()

    /**
     * 2026-12-22 真机反馈：自己冒出一个小标题、点开时会跳、展开很卡。
     * 平时只有小岛，换步骤也不冒字；窗口左右从来不动；手指按下时窗口就放到够高，展开的整个过程不再改窗口。
     */
    @Test fun staysQuietAndOpensWithoutMovingOrResizingTheWindow() {
        phone()
        walk(TASK_CAPSULE_TAG, "a-birth", 200, listOf(2, 6, 12, 20, 60, 200))
        assertEquals("新任务不冒字", null, drop())
        val rest = island()
        assertEquals("窗口只有岛那么高", rest.height, window.value.height.toFloat(), 5f)
        state.value = state.value.copy(plan = io.github.mangi.eta.agent.tool.PlanTool.Progress(2, 5, "把常点的那杯加进购物车"))
        for (frame in 1..60) { panel.advance(); assertEquals("换步骤也不冒字", null, drop()) }
        assertEquals("一直没改过窗口", 1, sizes.size)
        assertTrue("收着时读屏读不到卡片", stop() == null)

        press()
        val primed = sizes.size
        toggle()
        walk(TASK_CAPSULE_TAG, "d-open", 80, listOf(3, 6, 10, 80))
        val card = drop()!!
        assertEquals("岛不动", island().top, rest.top, 0.5f)
        assertTrue("卡片在状态栏下面", card.top >= BAR)
        assertEquals("展开的过程里窗口不变", primed, sizes.size)
        assertTrue("装得下卡片", window.value.height >= card.bottom - plan.top)
        assertEquals("接触摸的只有岛和卡片", 2, touch.value.size)
        assertTrue("卡片能用了", stop() != null)
        joined("展开以后")
        assertEquals("相连的那一截也点得到", card.top, (touch.value.first().bottom + plan.top).toFloat(), 1f)
        toggle()
        panel.advance(4)
        joined("收到一半")
        walk(TASK_CAPSULE_TAG, "e-close", 90, listOf(4, 8, 12, 90))
        assertEquals(null, drop())
        assertEquals(rest.height, window.value.height.toFloat(), 5f)
        assertEquals("收起后只有岛接触摸", 1, touch.value.size)
        assertEquals("左右从头到尾没动过", 1, sizes.map { it.width }.distinct().size)
    }

    /** 纯血鸿蒙：摄像头位置是按状态栏估的。状态栏在岛上面一层，把点击都收走了。 */
    private fun harmony() {
        hole = CameraHole.behindHarmonyBar(IntSize(822, 1000), BAR)
        plan = IslandPlan.of(hole, 822, 2f, BAR, covered = true)!!
        phone()
    }

    /** 手指碰得到的只有状态栏下面那一截：按在挂着的那句话正中间。 */
    private fun belowTheBar(): Offset = drop()!!.let { Offset(it.center.x, (maxOf(it.top, BAR.toFloat()) + it.bottom) / 2) }

    /** 2026-12-26 真机反馈：悬浮窗显示正常，点它没反应。看得见的岛大半在状态栏里，能点的那一截又看不见。 */
    @Test fun onHarmonyALineHangsBelowTheStatusBarAndARealTapOnItOpens() {
        harmony()
        walk(TASK_CAPSULE_TAG, "harmony-rest", 200, listOf(8, 14, 20, 200))
        val line = drop()!!
        assertTrue("看得见、点得到的一截至少 28dp 高：$line", line.bottom - maxOf(line.top, BAR.toFloat()) >= 28 * 2)
        val hit = touch.value.last()
        assertTrue("状态栏下能点的区域至少 44dp", hit.top + plan.top >= BAR && hit.height >= 44 * 2)
        assertTrue("点击区在窗口之内", hit.bottom <= window.value.height)
        joined("平时")
        val rest = window.value
        assertTrue("收着时窗口不横在整条标题栏上：$rest", rest.width < plan.cardWidth * 0.7f)
        assertEquals("从出现到停稳没改过窗口", 1, sizes.size)

        // 最下面一格也要点得到，黑底本身只有约 35dp 高。
        val at = Offset(line.center.x, (hit.bottom + plan.top - 1).toFloat())
        val down = android.os.SystemClock.uptimeMillis()
        panel.touch(android.view.MotionEvent.ACTION_DOWN, at.x, at.y, down)
        walk(TASK_CAPSULE_TAG, "harmony-press", 6, listOf(6))
        assertEquals("手指还按着时窗口不能变", 1, sizes.size)
        panel.touch(android.view.MotionEvent.ACTION_UP, at.x, at.y, down)
        walk(TASK_CAPSULE_TAG, "harmony-open", 80, listOf(3, 6, 10, 16, 80))
        assertTrue("一点就展开", open.value && stop() != null)
        assertEquals("只放大了一次", 2, sizes.size)
        joined("展开以后")

        val head = Offset(drop()!!.left + 60, drop()!!.top + 40)
        val again = android.os.SystemClock.uptimeMillis()
        panel.touch(android.view.MotionEvent.ACTION_DOWN, head.x, head.y, again)
        panel.advance(4)
        panel.touch(android.view.MotionEvent.ACTION_UP, head.x, head.y, again)
        walk(TASK_CAPSULE_TAG, "harmony-close", 90, listOf(4, 8, 14, 90))
        assertTrue("再点收起", !open.value)
        assertEquals("回到原来那么大", rest, window.value)
        assertEquals("那句话还挂着", line, drop())
    }

    /** 换步骤时那句话跟着换，黑底的宽度滑过去，窗口不动。 */
    @Test fun onHarmonyTheLineFollowsTheStepWithoutJumping() {
        harmony()
        walk(TASK_CAPSULE_TAG, "harmony-step-before", 120, emptyList())
        for (words in listOf("把常点的那杯冰拿铁加进购物车", "付款")) {
            state.value = state.value.copy(plan = io.github.mangi.eta.agent.tool.PlanTool.Progress(2, 5, words))
            var last = drop()!!.width
            for (frame in 1..60) {
                panel.advance(); check(TASK_CAPSULE_TAG, "换成「$words」第 $frame 帧")
                val now = drop()!!.width
                assertTrue("第 $frame 帧跳了 ${now - last}", kotlin.math.abs(now - last) < 60)
                last = now
            }
            panel.capture("island-harmony-step-${words.length}")
            assertTrue("写着「$words」", panel.nodes().any { n -> n.layoutInfo.isPlaced && n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == words } })
        }
        assertEquals("一直没改过窗口", 1, sizes.size)
    }

    /** 手指往下划一小段也能点开；划的过程里窗口和卡片都不动。 */
    @Test fun onHarmonyAShortSwipeDownOpensAfterTheFingerLifts() {
        harmony()
        walk(TASK_CAPSULE_TAG, "harmony-swipe-before", 120, emptyList())
        val at = belowTheBar()
        val before = drop()!!
        val down = android.os.SystemClock.uptimeMillis()
        panel.touch(android.view.MotionEvent.ACTION_DOWN, at.x, at.y, down)
        for (step in 1..10) { panel.touch(android.view.MotionEvent.ACTION_MOVE, at.x, at.y + step * 10, down); panel.advance() }
        assertEquals("还没松手", before, drop()); assertEquals(1, sizes.size)
        panel.touch(android.view.MotionEvent.ACTION_UP, at.x, at.y + 100, down)
        walk(TASK_CAPSULE_TAG, "harmony-swipe", 60, emptyList())
        assertTrue(open.value && drop()!!.height > plan.band * 3)
    }

    /** 2026-12-23 用户反馈「大窗和悬浮窗分开了」：从岛一直黑到卡片，中间不能露出后面的画面。 */
    private fun joined(at: String) {
        val box = island()
        val card = drop()!!
        val image = panel.bitmap().also(panel::draw)
        for (x in listOf(box.left + 8, box.center.x + 40, box.right - 8)) for (y in (box.bottom - 4).toInt()..(card.top + 6).toInt()) {
            val pixel = image.getPixel(x.toInt(), y)
            val light = android.graphics.Color.red(pixel) + android.graphics.Color.green(pixel) + android.graphics.Color.blue(pixel)
            assertTrue("$at 岛和卡片断开了：($x, $y) 亮度 $light", light < 60)
        }
    }

    /** 手指真的按下、停一会儿、抬起。 */
    private fun tap(tag: String, phase: String) {
        val at = island().center
        val down = android.os.SystemClock.uptimeMillis()
        panel.touch(android.view.MotionEvent.ACTION_DOWN, at.x, at.y, down)
        walk(tag, "$phase-press", 6, listOf(6))
        panel.touch(android.view.MotionEvent.ACTION_UP, at.x, at.y, down)
    }

    /** 2026-12-22 真机反馈（2026122208）：一按，岛掉到屏幕中间，也没展开。 */
    @Test fun aRealTapOpensTheCardAndTheIslandStaysPut() {
        phone()
        walk(TASK_CAPSULE_TAG, "tap-rest", 100, emptyList())
        tap(TASK_CAPSULE_TAG, "tap")
        walk(TASK_CAPSULE_TAG, "tap-open", 60, listOf(10, 60))
        assertTrue("一点就展开", open.value && drop() != null)
        assertEquals("卡片画在哪，按钮就在哪", drop()!!.top, panel.nodes().first { it.config.getOrNull(SemanticsProperties.TestTag) == ISLAND_CARD_TAG }.positionInRoot.y, 1f)
        tap(TASK_CAPSULE_TAG, "tap-again")
        walk(TASK_CAPSULE_TAG, "tap-close", 90, listOf(90))
        assertTrue("再点收起", !open.value && drop() == null)
    }

    @Test fun aSentenceTypedWhilePausedCanBeSent() {
        phone()
        panel.advance(100)
        toggle(); panel.advance(80)
        state.value = state.value.copy(phase = AgentOverlayPhase.PAUSED, status = AgentOverlayStatus.Paused)
        panel.advance(20)
        panel.capture("island-paused")
        panel.nodes().first { n -> n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { "补充" in it } }
            .config[SemanticsActions.OnClick].action!!.invoke()
        panel.advance(40)
        panel.capture("island-paused-typing-empty")
        panel.nodes().first { it.config.getOrNull(SemanticsActions.SetText) != null }.config[SemanticsActions.SetText].action!!
            .invoke(androidx.compose.ui.text.AnnotatedString("改成热的，少糖"))
        panel.advance(40)
        panel.capture("island-paused-typing")
        val send = panel.nodes().first { n -> n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() == listOf("发送") }
        assertTrue("够大，好点", send.boundsInRoot.width >= 48 * 2f - 1 && send.boundsInRoot.height >= 48 * 2f - 1)
        send.config[SemanticsActions.OnClick].action!!.invoke()
        panel.advance(40)
        assertEquals(listOf("改成热的，少糖"), sent)
        assertTrue("发完回到按钮那一排", panel.nodes().none { it.config.getOrNull(SemanticsActions.SetText) != null })
    }

    /** 键盘上的发送键也能发；没字时按了不算。 */
    @Test fun theKeyboardSendKeyWorksToo() {
        phone()
        panel.advance(100)
        toggle(); panel.advance(80)
        panel.nodes().first { n -> n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { "补充" in it } }
            .config[SemanticsActions.OnClick].action!!.invoke()
        panel.advance(40)
        fun field() = panel.nodes().first { it.config.getOrNull(SemanticsActions.SetText) != null }
        field().config[SemanticsActions.OnImeAction].action!!.invoke()
        panel.advance(20)
        assertTrue(sent.isEmpty())
        field().config[SemanticsActions.SetText].action!!.invoke(androidx.compose.ui.text.AnnotatedString("快一点"))
        panel.advance(10)
        field().config[SemanticsActions.OnImeAction].action!!.invoke()
        panel.advance(40)
        assertEquals(listOf("快一点"), sent)
    }

    /** 按下又滑走：窗口过一会儿自己缩回去，不留一大块透明的在那儿。 */
    @Test fun aPressThatNeverOpensGivesTheSpaceBack() {
        phone()
        panel.advance(100)
        press()
        assertTrue(window.value.height > plan.band * 3)
        panel.advance(100)
        assertTrue("缩回去了", window.value.height < plan.band * 1.5f)
    }

    /** 2026-12-22 真机：卡片开着时窗口被拆掉重建，整张卡片塞进收起那么大的窗口，剩一个白方框。 */
    @Test fun aWindowRebuiltWhileOpenIsBigEnoughForTheCard() {
        phone(startOpen = true)
        walk(TASK_CAPSULE_TAG, "rebuilt", 40, listOf(40))
        assertTrue(drop()!!.height > plan.band * 3)
    }

    @Test fun waitingForYouStaysOnScreenAndCanBeTapped() {
        phone()
        walk(TASK_CAPSULE_TAG, "attention-before", 100, listOf(100))
        val before = island()
        val size = window.value
        state.value = AgentOverlayState.Initial.copy(status = AgentOverlayStatus.ContinuationUnavailable)
        walk(TASK_CAPSULE_TAG, "attention", 40, (1..24).toList() + 40)
        val waiting = island()
        assertTrue("两边都变宽了", waiting.left < before.left && waiting.right > before.right)
        walk(TASK_CAPSULE_TAG, "attention-still", 260, listOf(260))
        assertEquals("一直留着，不反复跳", waiting, island())
        assertEquals("短话不占窗口高度", size, window.value)
        assertEquals("没有垂下来的黑底", null, drop())
        assertEquals("只有小岛能点", 1, touch.value.size)
        val node = panel.nodes().first { it.config.getOrNull(SemanticsProperties.TestTag) == TASK_CAPSULE_TAG }
        assertTrue(node.config[SemanticsProperties.ContentDescription].any { "需要你处理" in it })
        tap(TASK_CAPSULE_TAG, "attention")
        walk(TASK_CAPSULE_TAG, "attention-open", 60, listOf(60))
        assertTrue("点开就看到处理办法", open.value && panel.nodes().any { n -> n.layoutInfo.isPlaced &&
            n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "请打开对话补充内容" } })
        panel.click(panel.nodes().first { n -> n.layoutInfo.isPlaced &&
            n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains("打开会话") })
        assertEquals("从卡片直接打开对话", 1, openedChat)
    }

    /** 2026-12-22 用户要求：应用全屏时收起来。缩回摄像头里、窗口只剩一像素、不接触摸；退出全屏再长出来，不重说那句话。 */
    @Test fun fullscreenRemovesTheSpokenHintBeforeItFinishesFading() {
        harmony()
        panel.advance(140)
        fun hasHint() = panel.nodes().any { it.config.getOrNull(SemanticsProperties.TestTag) == ISLAND_DROP_TAG }
        assertTrue(hasHint())
        fullscreen.value = true
        panel.advance(3)
        assertTrue(touch.value.isEmpty())
        assertTrue(!hasHint())
        panel.advance(90)
        assertEquals(1, window.value.height)
        fullscreen.value = false
        panel.advance(140)
        assertTrue(hasHint() && touch.value.size == 2)
    }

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
        assertEquals("回来也不冒字", null, drop())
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

    @Test fun replacingAComputerSessionUnderTheFingerDoesNotOpenItsSuccessor() {
        val rows = mutableStateOf(listOf(DesktopCapsuleTask("a", "排在前面"), DesktopCapsuleTask("b", "排在后面")))
        val opened = mutableListOf<String>()
        window.value = IntSize(plan.cardWidth, 900)
        content.value = { DesktopTaskCapsule(rows.value, true, {}, { opened += it }, {}, island = plan) }
        stage()
        panel.advance(80)
        fun point(title: String) = panel.nodes().first { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == title } == true
        }.boundsInRoot.center
        val down = android.os.SystemClock.uptimeMillis()
        val p = point("排在前面")
        panel.touch(android.view.MotionEvent.ACTION_DOWN, p.x, p.y, down)
        panel.advance(5)
        rows.value = listOf(DesktopCapsuleTask("c", "新来的"), rows.value.last())
        panel.advance(18)
        panel.touch(android.view.MotionEvent.ACTION_UP, p.x, p.y, down)
        panel.advance(5)
        assertTrue(opened.isEmpty())
        val q = point("新来的")
        val second = android.os.SystemClock.uptimeMillis()
        panel.touch(android.view.MotionEvent.ACTION_DOWN, q.x, q.y, second)
        panel.advance(4)
        panel.touch(android.view.MotionEvent.ACTION_UP, q.x, q.y, second)
        panel.advance(5)
        assertEquals(listOf("c"), opened)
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
        val width = window.value.width
        stage()
        walk(DESKTOP_CAPSULE_TAG, "pc", 60, listOf(60))
        walk(DESKTOP_CAPSULE_TAG, "pc-rest", 200, listOf(200))
        tap(DESKTOP_CAPSULE_TAG, "pc"); walk(DESKTOP_CAPSULE_TAG, "pc-open", 60, listOf(60))
        assertTrue("装得下卡片", window.value.height >= drop()!!.bottom - plan.top)
        assertEquals("左右不动", width, window.value.width)
        // 屏幕没变：不重建；变了：换个地方重新画，而且从收起的样子开始。
        capsule.refit(); assertEquals(0, removed)
        place = CapsulePlacement(plan.copy(top = plan.top + 4), 0, plan.top + 4)
        capsule.refit(); assertEquals(1, removed)
        assertTrue("重建后窗口是收起那么大", window.value.height < plan.band * 1.5f)
        capsule.update(emptyList()); assertEquals(2, removed)
    }
}
