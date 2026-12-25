package io.github.mangi.eta.ui.library

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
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

    @Test @Config(qualifiers = "zh-rCN-w250dp-h680dp-mdpi")
    fun narrowLargeDark() = render(true, 2f, "cover-font200-dark", listOf(LibraryLayout.Gallery))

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
        val failures = mutableListOf<AssertionError>()
        try {
            for (layout in variants) {
                // Store the actual onTextLayout values outside composition, never invalidate layout.
                val measuredLabels = mutableMapOf<String, TextLayoutResult>()
                val panel = Stage3TestPanel(host.get(), dark, scale) {
                    LibraryContent(LibraryState(entries, false), {}, { _, _ -> }, load = { entry ->
                        when (entry.kind) {
                            LibraryKind.CHART -> LibraryPreview.Plot(Chart(ChartKind.BAR, "", if (entry == entries[0])
                                listOf(Mark("A", 20.0), Mark("B", 9.0), Mark("C", 17.0))
                                else listOf(Mark("D", 5.0), Mark("E", 32.0), Mark("F", 13.0))))
                            LibraryKind.TABLE -> LibraryPreview.Rows(listOf(listOf("日期", "进度"), listOf("一月", "18"), listOf("二月", "20")))
                            LibraryKind.FILE -> LibraryPreview.Missing
                            else -> LibraryPreview.OpenOriginal
                        }
                    }, layout = layout, onFilterTextLayout = { label, measured -> measuredLabels[label] = measured })
                }
                try {
                    // 画面读出来会淡进来（2026122602），量的是停稳以后的样子。
                    panel.advance(30)
                    // Retain actual pixels even if a subsequent accessibility assertion fails.
                    panel.capture("library39/$tag/${layout.name}")
                    assertTrue(panel.nodes().isNotEmpty())
                    val nodes = panel.nodes()
                    // The merged/clickable label node may not be the layout owner.
                    val actualLayouts = nodes.flatMap { candidate ->
                        val actual = mutableListOf<TextLayoutResult>()
                        candidate.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(actual)
                        actual
                    }
                    val filterLabels = listOf("全部", "网页", "图表", "表格", "图片", "文件")
                    fun geometry(layout: TextLayoutResult): String =
                        "size=${layout.size}, paragraph=${layout.multiParagraph.width}x${layout.multiParagraph.height}, " +
                            "constraints=${layout.layoutInput.constraints}, lines=${layout.lineCount}, " +
                            "overflowWidth=${layout.didOverflowWidth}, overflowHeight=${layout.didOverflowHeight}, " +
                            "ellipsized=${(0 until layout.lineCount).map(layout::isLineEllipsized)}"
                    for (label in filterLabels) {
                        println("library39 $tag/$layout '$label' actual=${measuredLabels[label]?.let(::geometry)}; " +
                            "semantics=${actualLayouts.filter { it.layoutInput.text.text == label }.map(::geometry)}; " +
                            "bounds=${nodes.filter { it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } }.map { it.boundsInRoot }}")
                    }
                    for (label in filterLabels) {
                        val node = nodes.first { it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } }
                        assertTrue("$label start", node.boundsInRoot.left >= 0f)
                        assertTrue("$label end", node.boundsInRoot.right <= panel.root().let { (it as android.view.View).width } + 1f)
                        // A clickable's semantics can repeat the label without owning
                        // Text's layout action. Inspect all actual layout-producing nodes.
                        val layouts = actualLayouts.filter { it.layoutInput.text.text == label }
                        assertTrue("$label actual text layout (${layouts.size}); found ${actualLayouts.map { it.layoutInput.text.text }}",
                            layouts.isNotEmpty())
                        assertNotNull("$label actual onTextLayout missing", measuredLabels[label])
                        val measured = measuredLabels.getValue(label)
                        assertEquals(label, measured.layoutInput.text.text)
                        assertTrue("$label actual measured text (${geometry(measured)})", !measured.hasVisualOverflow)
                        assertTrue("$label actual measured lines", (0 until measured.lineCount).none(measured::isLineEllipsized))
                        assertTrue("$label text layout", layouts.all { !it.hasVisualOverflow })
                        assertTrue("$label semantics lines", layouts.all { result ->
                            (0 until result.lineCount).none(result::isLineEllipsized)
                        })
                        assertTrue("$label semantics agrees with actual measured layout", layouts.all {
                            it.size == measured.size && it.multiParagraph.width == measured.multiParagraph.width &&
                                it.multiParagraph.height == measured.multiParagraph.height && it.lineCount == measured.lineCount
                        })
                        var clickable = node
                        while (clickable.config.getOrNull(SemanticsActions.OnClick) == null)
                            clickable = clickable.parent ?: error("No $label click action")
                        assertTrue("$label touch width; bounds=${clickable.boundsInRoot}", clickable.boundsInRoot.width >= 44f)
                        assertTrue("$label touch height; bounds=${clickable.boundsInRoot}", clickable.boundsInRoot.height >= 44f)
                    }
                    assertTrue(nodes.any { it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "A · 20" } })
                    if (layout == LibraryLayout.Gallery && scale == 1f)
                        assertTrue(nodes.any { it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "E · 32" } })
                } catch (failure: AssertionError) {
                    failures += failure
                } finally { panel.close() }
            }
        } finally { host.pause().stop().destroy() }
        if (failures.isNotEmpty()) throw AssertionError("Failed ${failures.size} actual layout variants").apply {
            failures.forEach(::addSuppressed)
        }
    }
}
