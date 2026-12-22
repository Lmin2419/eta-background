package io.github.mangi.eta.ui.components

import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.ReasoningEffort
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 34 号第 4 节：思考强度滑块——读屏可调、点哪到哪、拖动松手才生效。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h760dp-mdpi")
class EtaEffortSliderTest {
    private val levels = listOf(ReasoningEffort.OFF, ReasoningEffort.DEFAULT, ReasoningEffort.LOW, ReasoningEffort.MEDIUM, ReasoningEffort.HIGH)

    @Test fun talkBackTapAndDragAllReachTheRightLevel() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val picked = mutableListOf<ReasoningEffort>()
        var selected by mutableStateOf(ReasoningEffort.DEFAULT)
        val panel = Stage3TestPanel(controller.get()) { EtaEffortSlider(levels, selected, { picked += it; selected = it }) }
        fun slider() = panel.nodes().first { it.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) != null }
        fun level(id: Int) = assertEquals(controller.get().getString(id), slider().config[SemanticsProperties.StateDescription])
        fun x(index: Int) = slider().boundsInRoot.let { it.left + 13f + (it.width - 26f) * index / levels.lastIndex }
        try {
            panel.advance(10)
            level(R.string.eta_effort_auto)
            slider().config[SemanticsActions.SetProgress].action!!.invoke(4f); panel.advance(30)
            assertEquals(listOf(ReasoningEffort.HIGH), picked); level(R.string.eta_effort_high)

            val y = slider().boundsInRoot.center.y
            var down = SystemClock.uptimeMillis()
            panel.touch(MotionEvent.ACTION_DOWN, x(2) + 6f, y, down); panel.advance(2)
            panel.touch(MotionEvent.ACTION_UP, x(2) + 6f, y, down); panel.advance(30)
            assertEquals("tap picks the nearest stop", listOf(ReasoningEffort.HIGH, ReasoningEffort.LOW), picked)

            down = SystemClock.uptimeMillis()
            panel.touch(MotionEvent.ACTION_DOWN, x(2), y, down); panel.advance(2)
            for (step in 1..10) { panel.touch(MotionEvent.ACTION_MOVE, x(2) + (x(0) - x(2)) * step / 10, y, down); panel.advance(1) }
            assertEquals("dragging only previews the level", 2, picked.size); level(R.string.eta_effort_off)
            panel.touch(MotionEvent.ACTION_UP, x(0), y, down); panel.advance(30)
            assertEquals(ReasoningEffort.OFF, picked.last()); assertEquals(3, picked.size)

            // 再拖回手势第一次组合时就选着的那一档：也要通知外面，不能拿旧的选中值比。
            down = SystemClock.uptimeMillis()
            panel.touch(MotionEvent.ACTION_DOWN, x(0), y, down); panel.advance(2)
            for (step in 1..10) { panel.touch(MotionEvent.ACTION_MOVE, x(0) + (x(1) - x(0)) * step / 10, y, down); panel.advance(1) }
            panel.touch(MotionEvent.ACTION_UP, x(1), y, down); panel.advance(30)
            assertEquals(ReasoningEffort.DEFAULT, picked.last()); assertEquals(4, picked.size)
        } finally { panel.close(); controller.pause().stop().destroy() }
    }
}
