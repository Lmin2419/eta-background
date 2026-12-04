package io.github.mangi.eta.ui.navigation

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.Stage3TestPanel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.yukonga.miuix.kmp.basic.Text
import org.junit.After
import io.github.mangi.eta.ui.components.flushMainLooperAfterTest

/** 20 号方案 20.1：首页 ↔ 对话页、对话首页 ↔ 全部对话这两层的推入过渡。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EtaLevelHostTest {
    /** 建了活动的测试最后把主线程消息跑完，见 [flushMainLooperAfterTest]。 */
    @After fun flushMainLooper() = flushMainLooperAfterTest()

    @Before fun setUp() = DeviceModeScreens.initEnvironment()

    @Test fun geometryMatchesTheSecondaryPagePush() {
        assertEquals(1f, EtaLevelGeometry.topOffset(0f))
        assertEquals(0f, EtaLevelGeometry.topOffset(1f))
        assertEquals(-0.25f, EtaLevelGeometry.baseOffset(1f))
        assertEquals(0.9f, EtaLevelGeometry.baseAlpha(1f), 0.0001f)
        assertEquals(1f, EtaLevelGeometry.baseAlpha(0f))
        // 越界的进度（弹簧收尾）不让页面跑出屏幕。
        assertEquals(0f, EtaLevelGeometry.topOffset(1.05f))
    }

    @Test fun pushesInHoldsTheBaseAndSlidesBack() {
        var deep by mutableStateOf(false)
        var baseCovered: Boolean? = null
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(activity.get(), reduceMotion = false, blur = false) {
            EtaLevelHost(
                deep = deep,
                base = {
                    baseCovered = LocalEtaLevelCovered.current
                    Box(Modifier.fillMaxSize().background(Color(0xFFE8F0FF)).testTag("level-base")) { Text("首页") }
                },
            ) {
                Box(Modifier.fillMaxSize().background(Color.White).testTag("level-top")) { Text("对话") }
            }
        }
        try {
            fun bounds(tag: String) = panel.nodes().singleOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == tag }?.boundsInRoot
            panel.advance(5)
            val width = bounds("level-base")!!.width
            assertNull("没进对话时不组合上面一层", bounds("level-top"))
            assertEquals(false, baseCovered)

            deep = true
            panel.advance(8)
            val midPush = bounds("level-top")!!
            assertTrue("推入到一半：对话页在屏幕中间 ${midPush.left}", midPush.left > 0f && midPush.left < width)
            assertNull("首页被盖住后读屏看不到", bounds("level-base"))
            assertEquals(true, baseCovered)
            panel.capture("level-mid-push")

            panel.advance(40)
            assertEquals(0f, bounds("level-top")!!.left, 0.5f)

            deep = false
            panel.advance(5)
            // boundsInRoot 会被屏幕左边裁掉，看右边缘：首页从让出 25% 的位置往回走。
            val midBack = bounds("level-base")!!
            assertTrue("返回到一半：首页从左边让出的位置回来 ${midBack.right}", midBack.right < width - 1f && midBack.right > 0.75f * width - 1f)
            assertNull("正在退出的对话页读屏看不到", bounds("level-top"))
            assertEquals(false, baseCovered)
            panel.capture("level-mid-back")

            panel.advance(40)
            assertNull("返回结束后对话页不再组合", bounds("level-top"))
            assertEquals(width, bounds("level-base")!!.right, 0.5f)
        } finally {
            runCatching { panel.close() }
            runCatching { activity.pause().stop().destroy() }
        }
    }

    @Test fun coldStartInTheTopLayerWarmsTheBaseLater() {
        var composedBase = false
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(activity.get(), reduceMotion = false, blur = false) {
            EtaLevelHost(deep = true, base = { composedBase = true; Text("首页") }) { Text("对话") }
        }
        try {
            panel.advance(2)
            assertFalse("首帧只组合对话页", composedBase)
            panel.advance(60)
            assertTrue("过一会儿再把首页组合好，返回手势一开始就能看到它", composedBase)
        } finally {
            runCatching { panel.close() }
            runCatching { activity.pause().stop().destroy() }
        }
    }
}
