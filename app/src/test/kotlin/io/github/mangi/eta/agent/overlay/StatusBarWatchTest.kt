package io.github.mangi.eta.agent.overlay

import android.app.Application
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.components.flushMainLooperAfterTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 2026-12-22 真机反馈：三星上胶囊完全不显示。
 *
 * 无障碍浮层在状态栏上面，系统只把「比它更靠上」的窗口的占位告诉它，所以它收到的信息里没有状态栏，读出来就是「不可见」。
 * 这里用系统自己的 InsetsState 算出三种情况的 WindowInsets，和真机上走的是同一段代码。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "zh-rCN-w411dp-h500dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StatusBarWatchTest {
    private lateinit var panel: Stage3TestPanel
    private val screen = Rect(0, 0, 822, 1000)

    @After fun tearDown() {
        StatusBarWatch.resetForTest()
        if (::panel.isInitialized) panel.close() else flushMainLooperAfterTest()
    }

    /** [bar] 为 null：这个窗口收到的信息里没有状态栏。 */
    private fun insets(bar: Boolean?): WindowInsets {
        val type = Class.forName("android.view.InsetsState")
        val state = type.getConstructor().newInstance()
        if (bar != null) {
            val source = type.getMethod("getOrCreateSource", Int::class.java, Int::class.java)
                .invoke(state, 1, WindowInsets.Type.statusBars())!!
            source.javaClass.getMethod("setFrame", Rect::class.java).invoke(source, Rect(0, 0, 822, 96))
            source.javaClass.getMethod("setVisible", Boolean::class.java).invoke(source, bar)
        }
        return type.methods.first { it.name == "calculateInsets" && it.returnType == WindowInsets::class.java }
            .invoke(state, screen, null, false, 0, 0, 0, 2032, 0, null) as WindowInsets
    }

    @Test fun onlyAStatusBarThatIsThereAndHiddenCountsAsFullscreen() {
        assertFalse("前提：没收到状态栏时系统读出来就是不可见", insets(null).isVisible(WindowInsets.Type.statusBars()))
        assertFalse(StatusBarWatch.hiddenIn(insets(null)))
        assertFalse(StatusBarWatch.hiddenIn(insets(true)))
        assertTrue(StatusBarWatch.hiddenIn(insets(false)))
    }

    private val tucked = mutableListOf<Boolean>()

    private fun capsule(island: IslandPlan?) {
        StatusBarWatch.dispatcher = kotlinx.coroutines.Dispatchers.Unconfined
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().get()
        panel = Stage3TestPanel(activity, reduceMotion = false) {
            AgentOverlayCapsule(AgentOverlayState.Initial, false, false, {}, {}, {}, {}, {}, {}, {}, island = island,
                onIslandTouchable = {}, onTucked = { tucked += it })
        }
        // 界面先画出来、开始收窗口占位了，再把真机上收到的那一份发给它。
        panel.advance(3)
        compose(activity.window.decorView)!!.dispatchApplyWindowInsets(insets(null))
        panel.advance(120)
    }

    private fun compose(view: View): View? = when (view) {
        is ComposeView -> view.getChildAt(0)
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { compose(view.getChildAt(it)) }
        else -> null
    }

    /** 状态栏真的藏起来时收起，回来再出现；一闪而过的不算。 */
    @Test fun followsTheRealStatusBar() {
        var bar: Boolean? = true
        StatusBarWatch.insetsForTest = { insets(bar) }
        capsule(IslandPlan.of(CameraHole(411, 48, 52, 52), 822, 2f, 96))
        assertTrue(shown())
        bar = false; StatusBarWatch.windowsChanged(); panel.advance(5)
        bar = true; panel.advance(60)
        assertFalse("切应用时闪一下不收：$tucked", true in tucked)
        bar = false; StatusBarWatch.windowsChanged(); panel.advance(60)
        assertEquals("全屏了", true, tucked.last())
        assertFalse(shown())
        bar = true; panel.advance(90)
        assertEquals("没有窗口事件，一秒内也会发现状态栏回来了", false, tucked.last())
        assertTrue(shown())
    }

    /** 这条路从来没见过显示着的状态栏（个别系统可能一直说藏着）：不信它，照常显示。 */
    @Test fun aSystemThatNeverReportsTheStatusBarIsNotBelieved() {
        StatusBarWatch.insetsForTest = { insets(false) }
        capsule(IslandPlan.of(CameraHole(411, 48, 52, 52), 822, 2f, 96))
        assertFalse(true in tucked)
        assertTrue(shown())
    }

    private fun shown() = panel.nodes().any { it.config.getOrNull(SemanticsProperties.TestTag) == TASK_CAPSULE_TAG }

    @Test fun anAccessibilityOverlayWithoutStatusBarInfoStillShowsTheIsland() {
        capsule(IslandPlan.of(CameraHole(411, 48, 52, 52), 822, 2f, 96))
        assertFalse("不能当成全屏收起来：$tucked", true in tucked)
        assertTrue(shown())
    }

    @Test fun anAccessibilityOverlayWithoutStatusBarInfoStillShowsThePill() {
        capsule(null)
        assertFalse("不能当成全屏收起来：$tucked", true in tucked)
        assertTrue(shown())
    }
}
