package io.github.mangi.eta.ui.library

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import java.io.File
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

    @Test fun twoThousandItemsOpenAndScrollInActualLazyGrid() {
        DeviceModeScreens.initEnvironment()
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val grid = LazyGridState()
        val many = (0 until 2000).map { i ->
            LibraryEntry("stress-fixture", LibraryKind.CHART, "样本 $i", 1766450000000L,
                listOf(LibraryReference("fixture-$i", i, 0)))
        }
        val start = System.nanoTime()
        val panel = Stage3TestPanel(host.get(), false, 1f) {
            LibraryContent(LibraryState(many, false), {}, { _, _ -> }, load = { LibraryPreview.Plot(
                Chart(ChartKind.BAR, "", listOf(Mark("A", 8.0), Mark("B", 14.0)))) }, grid = grid)
        }
        try {
            panel.advance(6)
            val first = (System.nanoTime() - start) / 1e6
            val timings = mutableListOf<Double>()
            var maxVisible = 0
            for (index in 100..1900 step 100) {
                val before = System.nanoTime()
                grid.requestScrollToItem(index)
                panel.advance(3)
                timings += (System.nanoTime() - before) / 1e6
                assertTrue(grid.firstVisibleItemIndex >= index - 2)
                maxVisible = maxOf(maxVisible, grid.layoutInfo.visibleItemsInfo.size)
            }
            assertTrue(maxVisible in 1..30)
            val ordered = timings.sorted()
            val report = File("build/reports/eta-stage3/library39/grid2000.txt")
            report.parentFile?.mkdirs()
            report.writeText("Robolectric actual lazy grid; synthetic refs, not phone FPS\n" +
                "first6FramesMs=$first; visibleMax=$maxVisible; allScroll3FrameMs=$timings\n" +
                "medianMs=${ordered[ordered.size / 2]}; p95Ms=${ordered[(ordered.size * 0.95).toInt().coerceAtMost(ordered.lastIndex)]}\n")
        } finally { panel.close(); host.pause().stop().destroy() }
    }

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
