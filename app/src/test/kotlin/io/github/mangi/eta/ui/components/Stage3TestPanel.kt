package io.github.mangi.eta.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.ui.app.AgentAppTheme
import io.github.mangi.eta.ui.theme.EtaMotion
import io.github.mangi.eta.ui.theme.EtaTheme
import java.io.File
import java.time.Duration
import kotlinx.coroutines.*
import org.robolectric.Shadows.shadowOf
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled

/** Uses the same native rendering and frame clock for the before/after comparison. */
internal class Stage3TestPanel(activity: ComponentActivity, dark: Boolean = false, fontScale: Float = 1f, reduceMotion: Boolean = true, blur: Boolean = true, content: @Composable () -> Unit) {
    private val clock = BroadcastFrameClock()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + clock)
    private val recomposer = Recomposer(scope.coroutineContext)
    internal val view = ComposeView(activity)
    init {
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        view.setParentCompositionContext(recomposer)
        view.setContent {
            // 字体缩放放在最外层（和真机的系统字体设置一样），COUI 弹层宿主也跟着放大。
            CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides
                androidx.compose.ui.unit.Density(androidx.compose.ui.platform.LocalDensity.current.density, fontScale)) {
            AgentAppTheme(AppearanceSettings(themeMode = if (dark) io.github.mangi.eta.data.model.AppearanceThemeMode.DARK else io.github.mangi.eta.data.model.AppearanceThemeMode.LIGHT, blurEnabled = blur), false) {
                EtaTheme(colors = EtaTheme.colors, motion = EtaMotion(reduceMotion)) {
                    CompositionLocalProvider(LocalSquircleEnabled provides false) {
                        Box(Modifier.fillMaxSize()) { content() }
                    }
                }
            }
            }
        }
        activity.setContentView(view)
    }
    private fun findRoot(node: View): ViewRootForTest? {
        if (node is ViewRootForTest) return node
        if (node is android.view.ViewGroup) for (i in 0 until node.childCount) findRoot(node.getChildAt(i))?.let { return it }
        return null
    }
    fun root(): ViewRootForTest = findRoot(view) ?: error("No Compose root")
    /** 主窗口在前，其后是弹出窗口（COUI 菜单、半窗是独立窗口）。 */
    fun roots(): List<ViewRootForTest> {
        val main = root()
        val others = runCatching {
            val manager = org.robolectric.util.ReflectionHelpers.callStaticMethod<Any>(Class.forName("android.view.WindowManagerGlobal"), "getInstance")
            val views = org.robolectric.util.ReflectionHelpers.getField<List<View>>(manager, "mViews")
            views.mapNotNull { findRoot(it) }.filter { it !== main }
        }.getOrDefault(emptyList())
        return listOf(main) + others
    }
    fun nodes(): List<SemanticsNode> {
        // 读屏看不到的整层（被盖住的首页、正在退出的上一层，见 EtaLevelHost）测试里也不算。
        fun visit(node: SemanticsNode): List<SemanticsNode> =
            if (node.config.contains(androidx.compose.ui.semantics.SemanticsProperties.HideFromAccessibility)) emptyList()
            else listOf(node) + node.children.flatMap(::visit)
        return roots().flatMap { root ->
            if (root !== root()) runCatching { root.measureAndLayoutForTest() }
            visit(root.semanticsOwner.unmergedRootSemanticsNode)
        }
    }
    fun advance(frames: Int = 1) = repeat(frames) {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        clock.sendFrame(SystemClock.uptimeMillis() * 1_000_000L)
        root().measureAndLayoutForTest()
    }
    /** 重画对比时锁定帧间距。Native 绘制本身也会推进 Robolectric 的系统时钟。 */
    fun advanceAt(frameNanos: Long) {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        clock.sendFrame(frameNanos)
        root().measureAndLayoutForTest()
    }
    fun bitmap(): Bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    fun draw(bitmap: Bitmap) = view.draw(Canvas(bitmap))
    /** 连同弹出的独立窗口一起画（整页表单在没有浮层宿主时是一个 Dialog 窗口）。 */
    fun drawWithWindows(bitmap: Bitmap) {
        draw(bitmap)
        roots().drop(1).forEach { root ->
            runCatching { root.measureAndLayoutForTest() }
            val window = (root as View).rootView
            val at = IntArray(2).also(window::getLocationOnScreen)
            Canvas(bitmap).apply { translate(at[0].toFloat(), at[1].toFloat()); window.draw(this) }
        }
    }
    fun capture(name: String, windows: Boolean = false) {
        val bitmap = bitmap()
        try {
            if (windows) drawWithWindows(bitmap) else draw(bitmap)
            val target = File("build/reports/eta-stage3/$name.png")
            target.parentFile?.mkdirs()
            target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally { bitmap.recycle() }
    }
    /** 收尾后把主线程消息跑完，原因见 [flushMainLooperAfterTest]。 */
    fun close() {
        view.disposeComposition(); recomposer.cancel(); scope.cancel()
        flushMainLooperAfterTest()
    }
    fun touch(action: Int, x: Float, y: Float, downTime: Long = SystemClock.uptimeMillis()) {
        val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
        (root() as View).dispatchTouchEvent(event)
        event.recycle()
    }
    fun click(node: SemanticsNode) {
        var target: SemanticsNode? = node
        while (target?.config?.getOrNull(SemanticsActions.OnClick) == null) target = target?.parent ?: error("No click action")
        target.config[SemanticsActions.OnClick].action!!.invoke()
        advance(2)
    }
}

/** Checks the typeset text, including duplicate labels in an expanded list. */
internal fun Stage3TestPanel.assertSystemText(label: String, expectedScale: Float? = null, expectedWeight: FontWeight? = null) {
    val layouts = nodes().filter { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }
    }.flatMap { node ->
        val results = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        results.filter { it.layoutInput.text.text == label }
    }
    org.junit.Assert.assertTrue("Missing text layout for $label", layouts.isNotEmpty())
    layouts.forEach { layout ->
        if (expectedWeight != null) {
            org.junit.Assert.assertEquals("Font weight for $label", expectedWeight, layout.layoutInput.style.fontWeight)
        }
        if (expectedScale != null) {
            org.junit.Assert.assertEquals("Font scale for $label", expectedScale, layout.layoutInput.density.fontScale, 0.001f)
        }
        val family = layout.layoutInput.style.fontFamily ?: FontFamily.Default
        org.junit.Assert.assertTrue("$label uses $family", family == FontFamily.Default || family == FontFamily.SansSerif)
    }
}

/**
 * 测试最后把主线程消息跑完（两帧）。活动销毁、拆组合时会写状态，Compose 的全局快照通知随即往
 * `AndroidUiDispatcher.Main` 排一次调度；Robolectric 在测试之间清空主线程队列，这条消息丢了，调度器就一直以为
 * 「已经排过」，同一进程里之后用普通 ComposeView 的测试再也收不到协程调度（2026120404：`ChatHistoryPagingTest`
 * 排在新测试后面就过不了）。建活动的测试在 `@After` 里调它。
 */
fun flushMainLooperAfterTest() {
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
}
