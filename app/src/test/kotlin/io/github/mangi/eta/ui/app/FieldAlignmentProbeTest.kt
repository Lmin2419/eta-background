package io.github.mangi.eta.ui.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.theme.EtaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 量具自检：真正居中的框量出来接近 0；按旧对话输入框的写法（顶对齐 + 最小 44dp）量出偏上约 3dp。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FieldAlignmentProbeTest {
    @Composable private fun Field(name: String, alignment: Alignment, vertical: Int) {
        val state = rememberTextFieldState()
        Box(Modifier.padding(16.dp).fillMaxWidth().height(44.dp).background(Color(0xFFE5E5EA), RoundedCornerShape(22.dp))
            .padding(horizontal = 16.dp, vertical = vertical.dp), contentAlignment = alignment) {
            if (state.text.isEmpty()) BasicText("有什么要我做的？", Modifier.semantics { }, style = EtaTheme.type.body.copy(color = Color(0xFF8E8E93)))
            BasicTextField(state, Modifier.fillMaxWidth().semantics { contentDescription = name }, textStyle = EtaTheme.type.body,
                lineLimits = TextFieldLineLimits.MultiLine(1, 8))
        }
    }

    @Test fun centeredFieldReadsZeroAndTopAlignedFieldReadsHigh() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(controller.get()) {
            Column {
                Field("居中", Alignment.CenterStart, 0)
                Field("顶对齐", Alignment.TopStart, 6)
            }
        }
        val probe = FieldAlignmentProbe { panel }
        try {
            panel.advance(5)
            probe.measureVisible("自检") { it.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() ?: "?" }
        } finally { panel.close(); controller.pause().stop().destroy() }
        val results = probe.results()
        println(results.joinToString("\n") { it.line() } + "\n" + probe.notes.joinToString("\n"))
        fun of(label: String, kind: String) = results.single { it.raw.label == label && it.raw.kind == kind }
        for (kind in listOf("输入", "占位")) {
            val centered = of("居中", kind)
            assertFalse(centered.line(), centered.bad)
            assertEquals(centered.line(), 0f, centered.offsetDp, 0.75f)
            // 框边按颜色突变找：抗锯齿那一圈算在框外，量的那一列靠近胶囊圆头时也会短一点，上下对称，中心不受影响。
            assertTrue(centered.line(), centered.boxDp in 38f..44.5f)
            val top = of("顶对齐", kind)
            assertTrue(top.line(), top.bad && top.offsetDp < -2f)
        }
    }

    /** 带例子的长标签：有字时缩到上面、只留名字（34 号第 4 节），正文在它下面，不能当成没居中。 */
    @Test fun shortenedFloatingLabelIsRecognised() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(controller.get()) {
            val text = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
            // 灰底是半透明的，量具靠颜色找框边，下面要垫一层页面底色。
            Box(Modifier.fillMaxWidth().background(EtaTheme.colors.canvas).padding(16.dp)) {
                io.github.mangi.eta.ui.components.EtaTextField(text.value, { text.value = it }, Modifier.fillMaxWidth(),
                    label = "任务名称（如：每日晚间简报）", singleLine = true)
            }
        }
        val probe = FieldAlignmentProbe { panel }
        try {
            panel.advance(5)
            probe.measureVisible("自检") { "长标签" }
        } finally { panel.close(); controller.pause().stop().destroy() }
        val typed = probe.results().singleOrNull { it.raw.kind == "输入" } ?: error(probe.notes.joinToString("\n"))
        assertTrue(typed.line(), typed.raw.floating)
        assertFalse(typed.line(), typed.bad)
    }
}
