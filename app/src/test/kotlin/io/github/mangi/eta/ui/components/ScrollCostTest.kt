package io.github.mangi.eta.ui.components

import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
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

/** 二级页滑动时该动的只有新滚进来的行和顶栏：整个列表不能跟着重新组合。 */
@OptIn(InternalComposeTracingApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScrollCostTest {
    @After fun tearDown() { Composer.setTracer(null); flushMainLooperAfterTest() }

    @Test fun collapsingTheTitleDoesNotRebuildTheList() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().get()
        val panel = Stage3TestPanel(activity, reduceMotion = false) {
            MiuixScaffoldPage(title = "T", onBack = {}) {
                items(60, key = { it }) { EtaPreferenceGroupItem(isFirst = it == 0, isLast = it == 59) { EtaPreference(title = "Row $it", onClick = {}) } }
            }
        }
        panel.advance(30)
        val calls = HashMap<String, Int>()
        val perFrame = ArrayList<Int>()
        var now = 0
        Composer.setTracer(object : CompositionTracer {
            override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) { now++; calls.merge(info.substringBefore(" ("), 1, Int::plus) }
            override fun traceEventEnd() = Unit
            override fun isTraceInProgress() = true
        })
        val bitmap = panel.bitmap()
        val down = android.os.SystemClock.uptimeMillis()
        var y = 1400f
        panel.touch(MotionEvent.ACTION_DOWN, 400f, y, down)
        // 往上推到大标题收起，再拉回顶部让它展开。
        for (step in List(24) { -24f } + List(28) { 24f }) {
            y += step; now = 0
            panel.touch(MotionEvent.ACTION_MOVE, 400f, y, down); panel.advance(1); panel.draw(bitmap)
            perFrame += now
        }
        panel.touch(MotionEvent.ACTION_UP, 400f, y, down)
        Composer.setTracer(null)
        panel.close()
        assertTrue("真的滑动了：$perFrame", calls.isNotEmpty())
        assertEquals("列表不该重新组合：$perFrame", 0, calls["androidx.compose.foundation.lazy.LazyColumn"] ?: 0)
        assertEquals("页面骨架不该重新组合", 0, calls.keys.count { it.endsWith("EtaCouiScaffold") || it.endsWith("EtaCouiLazyPage") })
        assertTrue("多数帧什么都不用重组：$perFrame", perFrame.count { it == 0 } > perFrame.size / 2)
    }
}
