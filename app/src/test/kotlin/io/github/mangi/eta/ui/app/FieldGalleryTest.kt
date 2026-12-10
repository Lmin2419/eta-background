package io.github.mangi.eta.ui.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.components.EtaFormField
import io.github.mangi.eta.ui.components.EtaSearchField
import io.github.mangi.eta.ui.components.Stage3TestPanel
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.yukonga.miuix.kmp.basic.TextField

/**
 * 各类输入框空着、有字两种样子各截一张图（build/reports/eta-stage3/field-gallery-*.png），并用量具量一遍；
 * 对话页底部输入胶囊单独量：单行时占位文字和输入文字都要上下居中（用户 2026-12-10 反馈过偏上）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FieldGalleryTest {
    @Composable private fun Gallery(filled: Boolean) {
        // 白底（和底部面板、设置页卡片一样）：浅灰输入框放在白底上，框边颜色只差一点，量具也要找得到。
        Column(Modifier.fillMaxWidth().background(androidx.compose.ui.graphics.Color.White).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            var a by remember { mutableStateOf(if (filled) "国国 Ag 888" else "") }
            TextField(a, { a = it }, label = "Miuix 标签", singleLine = true, modifier = Modifier.fillMaxWidth())
            var b by remember { mutableStateOf(if (filled) "国国 Ag 888" else "") }
            TextField(b, { b = it }, label = "Miuix 占位", useLabelAsPlaceholder = true, singleLine = true, modifier = Modifier.fillMaxWidth())
            var g by remember { mutableStateOf(if (filled) "国国 Ag 888" else "") }
            top.yukonga.miuix.kmp.glass.GlassTextField(g, { g = it }, label = "玻璃占位", useLabelAsPlaceholder = true, singleLine = true, modifier = Modifier.fillMaxWidth())
            // 终端命令行的写法：等宽字、尾部 44dp 发送钮（UserTerminalScreen.InputPanel）。
            var t by remember { mutableStateOf(if (filled) "国国 Ag 888" else "") }
            TextField(t, { t = it }, label = "终端命令", useLabelAsPlaceholder = true, singleLine = true, modifier = Modifier.fillMaxWidth(),
                textStyle = top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles.body2.copy(fontFamily = io.github.mangi.eta.ui.components.EtaMonospace),
                trailingIcon = { androidx.compose.foundation.layout.Box(Modifier.padding(end = 8.dp).size(44.dp)
                    .background(androidx.compose.ui.graphics.Color(0xFFD97757), androidx.compose.foundation.shape.RoundedCornerShape(18.dp))) })
            var c by remember { mutableStateOf(if (filled) "国国 Ag 888" else "") }
            EtaFormField(c, { c = it }, "表单行", keyboardOptions = KeyboardOptions.Default)
            var d by remember { mutableStateOf(if (filled) "国国 Ag 888" else "") }
            EtaSearchField(d, { d = it }, "搜索框", Modifier.fillMaxWidth())
        }
    }

    @Test fun gallery() {
        for (filled in listOf(false, true)) {
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
            val panel = Stage3TestPanel(controller.get()) { Gallery(filled) }
            val probe = FieldAlignmentProbe { panel }
            try {
                panel.advance(8)
                panel.capture("field-gallery-" + if (filled) "filled" else "empty")
                if (!filled) probe.measureVisible("图库") { node ->
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()
                        ?: node.config.getOrNull(SemanticsProperties.EditableText)?.text?.ifBlank { null }
                        ?: node.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text
                        ?: "第 ${(node.boundsInRoot.top / node.layoutInfo.density.density).toInt()}dp 处的框"
                }
            } finally { panel.close(); controller.pause().stop().destroy() }
            if (!filled) {
                val results = probe.results()
                val text = results.joinToString("\n") { it.line() } + "\n" + probe.notes.joinToString("\n")
                println("GALLERY\n$text")
                // Miuix 输入框（浮动标签、标签当占位、玻璃）和搜索框：空着时的标签 / 占位文字都量到了，而且都居中。
                assertTrue(text, results.count { it.raw.kind == "占位" } >= 5)
                assertTrue(text, results.none { it.bad })
            }
        }
    }

    @Test fun composerTextSitsInTheMiddleOfThePill() {
        io.github.mangi.eta.data.datastore.SettingsDataStore.init(org.robolectric.RuntimeEnvironment.getApplication())
        for (dark in listOf(false, true)) {
            var probe: FieldAlignmentProbe? = null
            val name = "composer-centering" + if (dark) "-dark" else "-light"
            val shot = DeviceModeScreens.capture(name, dark = dark, deviceMode = false, act = { panel ->
                probe = FieldAlignmentProbe { panel }.also { it.measureVisible("对话页") { "输入胶囊" } }
            }) { DeviceModeScreens.Home(DeviceModeScreens.sampleMessages, title = "本周工作进展") }
            // 校准要另开一个界面，放在截图的界面关掉以后再算。
            val results = probe!!.results()
            val notes = probe!!.notes
            // 底部 160dp 截出来放报告里看。
            val crop = android.graphics.Bitmap.createBitmap(shot.bitmap, 0, shot.bitmap.height - 320, shot.bitmap.width, 320)
            java.io.File("build/reports/eta-stage3/$name-crop.png").apply { parentFile?.mkdirs() }.outputStream().use {
                crop.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            val report = results.joinToString("\n") { it.line() } + "\n" + notes.joinToString("\n")
            println("COMPOSER $name\n$report")
            assertTrue(report, results.any { it.raw.kind == "输入" } && results.any { it.raw.kind == "占位" })
            assertTrue(report, results.none { it.bad })
        }
    }
}
