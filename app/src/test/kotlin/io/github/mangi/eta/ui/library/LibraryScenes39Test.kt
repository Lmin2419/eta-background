package io.github.mangi.eta.ui.library

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import io.github.mangi.eta.data.library.*
import io.github.mangi.eta.ui.artifact.Chart
import io.github.mangi.eta.ui.artifact.ChartKind
import io.github.mangi.eta.ui.artifact.Mark
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.Stage3TestPanel
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LibraryScenes39Test {
    private val entries = listOf(LibraryKind.CHART, LibraryKind.TABLE, LibraryKind.WEB, LibraryKind.CHART, LibraryKind.FILE)
        .mapIndexed { i, kind ->
            LibraryEntry("demo", kind, listOf("工作室本周进度", "月度计划", "本地任务页面", "非常长的标题用于验证完整阅读体验", "notes.txt")[i],
                1766450000000L, listOf(LibraryReference("fixture-$i", i, 0)))
        }

    @Test fun filterAndQuotedTableSample() {
        assertEquals(listOf(entries[0], entries[3]), filterLibrary(entries, LibraryKind.CHART, ""))
        assertEquals(listOf(entries[1]), filterLibrary(entries, null, "月度"))
        assertEquals(listOf(listOf("a", "b"), listOf("one,two", "line\nnext")), tableSample("a,b\n\"one,two\",\"line\nnext\"\n"))
    }

    @Test fun variantsLight() = render(false, 1f, "light", LibraryLayout.entries)
    @Test fun variantsDark() = render(true, 1f, "dark", LibraryLayout.entries)
    @Test @Config(qualifiers = "zh-rCN-w250dp-h680dp-mdpi")
    fun narrowLarge() = render(false, 2f, "cover-font200", listOf(LibraryLayout.Gallery))

    private fun render(dark: Boolean, scale: Float, tag: String, variants: List<LibraryLayout>) {
        DeviceModeScreens.initEnvironment()
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        try {
            for (layout in variants) {
                val panel = Stage3TestPanel(host.get(), dark, scale) {
                    LibraryContent(LibraryState(entries, false), {}, { _, _ -> }, load = { entry ->
                        when (entry.kind) {
                            LibraryKind.CHART -> LibraryPreview.Plot(Chart(ChartKind.BAR, "", listOf(Mark("A", 20.0), Mark("B", 9.0), Mark("C", 17.0))))
                            LibraryKind.TABLE -> LibraryPreview.Rows(listOf(listOf("日期", "进度"), listOf("一月", "18"), listOf("二月", "20")))
                            LibraryKind.FILE -> LibraryPreview.Missing
                            else -> LibraryPreview.OpenOriginal
                        }
                    }, layout = layout)
                }
                try {
                    panel.advance(6)
                    assertTrue(panel.nodes().isNotEmpty())
                    panel.capture("library39/$tag/${layout.name}")
                } finally { panel.close() }
            }
        } finally { host.pause().stop().destroy() }
    }
}
