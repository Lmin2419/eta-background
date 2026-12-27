package io.github.mangi.eta.agent.overlay

import android.app.Application
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import io.github.mangi.eta.agent.tool.PlanTool
import io.github.mangi.eta.ui.components.Stage3TestPanel
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 2026122607 分段取整的窗口边界和 44dp 的整段热区必须同时保留。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IslandFractionalTouch42Test {
    @Test @Config(qualifiers = "zh-rCN-w411dp-h500dp-300dpi")
    fun phone300() = verify(300, 360, 82, 83, desktop = false)

    @Test @Config(qualifiers = "zh-rCN-w411dp-h500dp-380dpi")
    fun desktop380() = verify(380, 456, 104, 105, desktop = true)

    @Test @Config(qualifiers = "zh-rCN-w411dp-h500dp-460dpi")
    fun phone460() = verify(460, 552, 126, 127, desktop = false)

    @Test @Config(qualifiers = "zh-rCN-w411dp-h500dp-xhdpi")
    fun desktop320() = verify(320, 384, 88, 88, desktop = true)

    private fun verify(dpi: Int, width: Int, oldHeight: Int, target: Int, desktop: Boolean) {
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = host.get()
        val metrics = activity.resources.displayMetrics
        assertEquals(dpi, metrics.densityDpi)
        val hole = CameraHole(metrics.widthPixels / 2, 72, 60, 60)
        val plan = checkNotNull(IslandPlan.of(hole, metrics.widthPixels, metrics.density, 180, covered = true))
        val size = IntSize(width, plan.dropTop + oldHeight)
        assertEquals(size, plan.windowSize(activity, CapsuleLevel.Small, 640))
        assertEquals(size, plan.windowSize(activity, CapsuleLevel.Line, 640))

        var touches = emptyList<IntRect>()
        var toggles = 0
        val panel = Stage3TestPanel(activity) {
            Box(Modifier.layout { measurable, constraints ->
                val placed = measurable.measure(Constraints.fixed(size.width, size.height))
                layout(constraints.maxWidth, constraints.maxHeight) { placed.place(0, 0) }
            }.clipToBounds(), propagateMinConstraints = true) {
                CompositionLocalProvider(LocalCapsulePart provides CapsulePart.Rest) {
                    if (desktop) {
                        DesktopTaskCapsule(listOf(DesktopCapsuleTask("work", "归档项目资料")), false,
                            { toggles++ }, {}, {}, fullscreen = false, island = plan, onIslandTouchable = { touches = it })
                    } else {
                        AgentOverlayCapsule(AgentOverlayState(plan = PlanTool.Progress(2, 5, "整理本周日程")),
                            false, false, { toggles++ }, {}, {}, {}, {}, {}, {},
                            island = plan, fullscreen = false, onIslandTouchable = { touches = it })
                    }
                }
            }
        }
        try {
            panel.advance(48)
            val shape = panel.nodes().firstNotNullOf { it.config.getOrNull(IslandShapeKey) }()
            assertEquals(plan.dropTop.toFloat(), checkNotNull(shape.drop).top, 0f)
            val bounds = panel.nodes().single {
                it.config.getOrNull(SemanticsProperties.TestTag) == ISLAND_DROP_TAG
            }.boundsInRoot
            assertEquals(target.toFloat(), bounds.height, 0f)
            assertEquals(size.height.toFloat(), bounds.bottom, 0f)
            assertEquals(2, touches.size)
            assertEquals(IntRect(bounds.left.toInt(), size.height - target, bounds.right.toInt(), size.height), touches.last())
            // 直接派发坐标事件，最上和最下的像素都要落在可展开的行上。
            for ((index, y) in listOf(bounds.top + 0.5f, bounds.bottom - 0.5f).withIndex()) {
                val down = SystemClock.uptimeMillis()
                panel.touch(MotionEvent.ACTION_DOWN, bounds.center.x, y, down)
                panel.advance(2)
                panel.touch(MotionEvent.ACTION_UP, bounds.center.x, y, down)
                panel.advance(8)
                assertEquals(index + 1, toggles)
            }
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }
}
