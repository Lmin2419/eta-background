package io.github.mangi.eta.ui.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import io.github.mangi.eta.ui.app.hub.ChatHubActions
import io.github.mangi.eta.ui.app.hub.PangHome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 首页的编辑框画在页面外面，要和卡片同一帧移动，侧栏盖上来时草稿也还在卡片里。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeDraftFollow38Test {
    private val lift = mutableFloatStateOf(0f)
    private val slide = mutableFloatStateOf(0f)
    private val available = mutableStateOf(true)
    private val relay = HomeDraftRelay()

    private fun run(check: (Stage3TestPanel) -> Unit) {
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val actions = ChatHubActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, onSendPrompt = {})
        val panel = Stage3TestPanel(host.get(), false, reduceMotion = false, blur = false) {
            HomeDraftHost(relay, true, available.value, 0, null) {
                Box(Modifier.fillMaxSize()
                    // 键盘升降走布局，侧栏和返回手势走图层，两条路都要跟得上。
                    .layout { measurable, constraints ->
                        val gone = lift.floatValue.toInt()
                        val child = measurable.measure(constraints.copy(minHeight = 0, maxHeight = constraints.maxHeight - gone))
                        layout(constraints.maxWidth, constraints.maxHeight) { child.place(0, 0) }
                    }
                    .graphicsLayer { translationX = slide.floatValue }) {
                    PangHome("PANG", actions)
                }
            }
        }
        try { check(panel) } finally { panel.close(); host.pause().stop().destroy() }
    }

    private fun Stage3TestPanel.editor() = nodes().single { it.config.contains(SemanticsActions.SetText) }

    private fun Stage3TestPanel.frame() {
        advance()
        val picture = bitmap()
        try { draw(picture) } finally { picture.recycle() }
    }

    @Test fun textMovesInTheSameFrameAsItsCard() = run { panel ->
        panel.advance(24)
        panel.editor().config[SemanticsActions.SetText].action!!(AnnotatedString("帮我整理这周的安排"))
        panel.advance(4)
        val late = mutableListOf<Float>()
        fun step(move: () -> Unit) {
            move()
            panel.frame()
            val card = relay.home!!.bounds
            val field = panel.editor().boundsInRoot
            late += maxOf(kotlin.math.abs(card.left - field.left), kotlin.math.abs(card.center.y - field.center.y))
        }
        repeat(10) { step { lift.floatValue += 24f } }
        repeat(10) { step { slide.floatValue += 24f } }
        assertTrue("text trails its card: $late", late.all { it <= 1f })
    }

    @Test fun draftStaysInTheCardUnderTheSidebar() = run { panel ->
        panel.advance(24)
        panel.editor().config[SemanticsActions.SetText].action!!(AnnotatedString("帮我整理这周的安排"))
        panel.advance(4)
        val at = panel.editor().boundsInRoot
        available.value = false
        panel.advance(2)
        val copy = panel.nodes().single { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "帮我整理这周的安排" }
        }
        panel.capture("home38/covered")
        assertEquals(at.left, copy.boundsInRoot.left, 1f)
        assertEquals(at.center.y, copy.boundsInRoot.center.y, 1f)
        available.value = true
        panel.advance(2)
        assertEquals("帮我整理这周的安排", panel.editor().config[SemanticsProperties.EditableText].text)
    }
}
