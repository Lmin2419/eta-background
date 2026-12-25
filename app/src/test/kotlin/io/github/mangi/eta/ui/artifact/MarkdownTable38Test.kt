package io.github.mangi.eta.ui.artifact

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.markdown.*
import io.github.mangi.eta.ui.theme.EtaTheme
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w360dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarkdownTable38Test {
    @Test fun parsedCellsOpenAsATableAndExportToCsv() {
        DeviceModeScreens.initEnvironment()
        val source = """
            | 城市 | 价格 | 备注 |
            | --- | ---: | --- |
            | 杭州 | 219 | A,B |
            | 南京 | 311 | "会议" |
            | 上海 | 99 | |
            | 苏州 | 58 | 周末 |
            | 深圳 | 166 | 假日 |
            | 成都 | 88 | 提前 |
            | 宁波 | 102 | 当天 |
            | 重庆 | 172 | 预约 |
        """.trimIndent()
        val table = StreamingGfmParserSession().parse(source, true).document.blocks.single() as MarkdownTable
        val artifact = table.asCsvArtifact()
        assertEquals("text/csv", artifact.exportKind().mime)
        val bytes = ByteArrayOutputStream()
        artifact.writeSource(bytes)
        val lines = bytes.toString("UTF-8").split("\r\n")
        assertEquals(9, lines.size)
        assertEquals("\"杭州\",\"219\",\"A,B\"", lines[1])
        assertEquals("\"南京\",\"311\",\"\"\"会议\"\"\"", lines[2])
        assertEquals("\"上海\",\"99\",\"\"", lines[3])
        for (dark in listOf(false, true)) {
            val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
            val panel = Stage3TestPanel(host.get(), dark = dark, blur = false) {
                val style = rememberMarkdownStyle(MarkdownTone.Answer)
                val document = remember(style) { staticMarkdownDocumentCache.parse(source, style.inline) }
                MarkdownContent(document, style, Modifier.fillMaxSize().background(EtaTheme.colors.canvas).padding(16.dp))
            }
            try {
                fun label(text: String) = panel.nodes().first { node ->
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text }
                }
                fun baseline(text: String): Float {
                    val node = label(text)
                    val results = mutableListOf<TextLayoutResult>()
                    assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action!!(results))
                    return node.positionInRoot.y + results.single().firstBaseline
                }
                panel.advance(12)
                assertEquals(baseline("杭州"), baseline("219"), 1f)
                assertEquals(baseline("重庆"), baseline("172"), 1f)
                panel.capture("markdown-table38-$dark")
                panel.click(label(host.get().getString(R.string.artifact_open)))
                panel.advance(35)
                val close = label(host.get().getString(R.string.artifact_close))
                val save = label(host.get().getString(R.string.artifact_save))
                assertTrue(close.boundsInRoot.bottom < save.boundsInRoot.top)
                label(host.get().getString(R.string.artifact_share))
                panel.capture("markdown-open38-$dark", windows = true)
                panel.click(close)
            } finally {
                panel.close()
                host.pause().stop().destroy()
            }
        }
    }
}
