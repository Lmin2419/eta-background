package io.github.mangi.eta.agent.overlay

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.theme.EtaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 手机任务胶囊的动画：出现、换一句话、展开，逐帧截图（build/reports/eta-stage3/capsule-motion-*.png）并钉住几条规矩。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w384dp-h300dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapsuleMotionFramesTest {
    @Test fun pillGrowsFromADotFollowsItsTextAndOpensInPlace() {
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        var state by mutableStateOf(AgentOverlayState.Initial)
        var expanded by mutableStateOf(false)
        var reported = 0
        val panel = Stage3TestPanel(host.get(), reduceMotion = false) {
            Box(Modifier.fillMaxSize().background(EtaTheme.colors.canvas)) {
                Column(Modifier.padding(start = 20.dp, top = 24.dp)) {
                    repeat(6) { Box(Modifier.padding(top = 18.dp).size(if (it % 2 == 0) 320.dp else 220.dp, 14.dp).background(EtaTheme.colors.surfaceSunken)) }
                }
                Box(Modifier.width(360.dp).align(Alignment.TopCenter)) {
                    AgentOverlayCapsule(state, expanded, false, {}, {}, {}, {}, {}, {}, {},
                        tasks = listOf(OverlayTaskItem("a", "帮我点一杯冰拿铁送到公司")), selectedTaskId = "a", onExpandedHeight = { reported = it })
                }
            }
        }
        var clock = 0
        fun pill() = panel.nodes().first { it.config.getOrNull(SemanticsProperties.TestTag) == TASK_CAPSULE_TAG }.layoutInfo.coordinates.boundsInRoot()
        fun shoot(phase: String, frames: List<Int>) {
            clock = 0
            for (f in frames) { panel.advance(f - clock); clock = f; panel.capture("capsule-motion-$phase-${f.toString().padStart(2, '0')}") }
        }
        try {
            shoot("a-birth", listOf(2, 5, 8, 11, 15, 30))
            val small = pill()
            assertEquals("一行高的药丸", 40f, small.height / 2, 1f)
            assertTrue("贴着字：${small.width / 2}dp", small.width / 2 in 70f..130f)
            state = state.copy(plan = io.github.mangi.eta.agent.tool.PlanTool.Progress(2, 5, "把常点的那杯加进购物车"))
            shoot("b-text", listOf(2, 5, 9, 14, 40))
            val wide = pill()
            assertTrue("换成长句子跟着变宽", wide.width > small.width + 80)
            assertEquals("居中，左右一起伸", small.center.x, wide.center.x, 1f)
            expanded = true
            shoot("c-open", listOf(2, 5, 9, 14, 20, 45))
            val open = pill()
            assertEquals("上边不动", wide.top, open.top, 0.5f)
            assertTrue(open.width > wide.width && open.height > wide.height * 3)
            // 收起：每一帧都不比上一帧大，走完正好是原来那粒药丸，中间没有「先变成一条宽的」。
            expanded = false
            var last = open
            repeat(60) { frame ->
                panel.advance(1)
                val now = pill()
                assertTrue("收起第 $frame 帧又变大了：$last → $now", now.width <= last.width + 1f && now.height <= last.height + 1f)
                if (now.height < wide.height + 4f) assertTrue("高度收完了宽度还没收：$now", now.width < wide.width * 1.15f)
                last = now
            }
            assertEquals("收回原来那么宽", wide.width, last.width, 1f)
            assertEquals("收回一行高", wide.height, last.height, 1f)
            assertEquals("停稳后报出的高度含上下留白", open.height + (CapsuleMetrics.MARGIN_TOP_DP + CapsuleMetrics.MARGIN_BOTTOM_DP) * 2f, reported.toFloat(), 2f)
        } finally { panel.close(); host.pause().stop().destroy() }
    }
}
