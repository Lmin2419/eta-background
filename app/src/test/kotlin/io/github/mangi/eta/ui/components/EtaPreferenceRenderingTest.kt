package io.github.mangi.eta.ui.components

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.graphics.Color as ComposeColor
import io.github.mangi.eta.ui.SettingsCategory
import io.github.mangi.eta.ui.SettingsCategoryCard
import io.github.mangi.eta.ui.SettingsEntryRow
import io.github.mangi.eta.ui.model.PermissionHealthUiState
import io.github.mangi.eta.ui.theme.EtaHue
import java.io.File
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class EtaPreferenceRenderingTest {
    @Test
    fun controlsKeepTheirTitlesWhenTrailingSlotsAreProvided() = withContent({
        Column {
            EtaSwitchPreference(title = "默认启用思考", summary = "测试摘要", checked = true, onCheckedChange = {})
            EtaCheckmarkRow(title = "默认开场白", selected = true, onClick = {})
            EtaDropdownPreference(
                title = "选择主题", items = listOf(top.yukonga.miuix.kmp.basic.DropdownItem(text = "跟随系统")),
                selectedIndex = 0, onSelectedIndexChange = {},
            )
        }
    }) { view ->
        val ownerView = view.getChildAt(0)
        val owner = ownerView.javaClass.getMethod("getSemanticsOwner").invoke(ownerView) as SemanticsOwner
        val nodes = descendants(owner.unmergedRootSemanticsNode)
        for (title in listOf("默认启用思考", "测试摘要", "默认开场白", "选择主题", "跟随系统")) {
            val node = nodes.firstOrNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == title } == true }
            assertNotNull("缺少可见文本：$title", node)
            assertTrue(node!!.boundsInRoot.width > 0f)
            assertTrue(node.boundsInRoot.height > 0f)
        }
    }

    @Test
    fun trailingSlotIsPlacedAfterTitleWithOrWithoutAnIcon() {
        for (hasIcon in listOf(false, true)) {
            var titleBounds: Rect? = null
            var actionBounds: Rect? = null
            withContent({
                EtaPreferenceRow(
                    title = null,
                    startAction = if (hasIcon) ({ Box(Modifier.size(24.dp)) }) else null,
                    titleContent = { Box(Modifier.size(80.dp, 20.dp).onGloballyPositioned { titleBounds = it.boundsInRoot() }) },
                ) {
                    Box(Modifier.size(44.dp, 24.dp).onGloballyPositioned { actionBounds = it.boundsInRoot() })
                }
            }) {
                assertNotNull(titleBounds)
                assertNotNull(actionBounds)
                val title = requireNotNull(titleBounds)
                val action = requireNotNull(actionBounds)
                // COUI 尺寸：左边距 16 + 图标格 24 + 间距 16。
                assertEquals(if (hasIcon) 56f else 16f, title.left, 0.5f)
                assertTrue(action.left > title.right)
                assertEquals(304f, action.right, 0.5f)
            }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun settingsHomeCategoryAndEntryUseTheSameTitleColumn() = withContent({
        Column {
            SettingsCategoryCard(listOf(SettingsCategory.Models), PermissionHealthUiState(emptyList()), {})
            EtaListGroup {
                SettingsEntryRow("Usage", null, EtaSymbols.InsightsFilled, EtaHue.Teal, {})
            }
        }
    }) { view ->
        val ownerView = view.getChildAt(0)
        val owner = ownerView.javaClass.getMethod("getSemanticsOwner").invoke(ownerView) as SemanticsOwner
        val nodes = descendants(owner.unmergedRootSemanticsNode)
        fun titleLeft(title: String): Float = nodes.first { n ->
            n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == title } == true
        }.boundsInRoot.left
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        try {
            view.draw(Canvas(bitmap))
            val out = File("build/reports/eta-stage2/edges38-left.png")
            requireNotNull(out.parentFile).mkdirs()
            out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally { bitmap.recycle() }
        assertEquals(titleLeft(view.context.getString(SettingsCategory.Models.title)), titleLeft("Usage"), 0.5f)
    }

    /** Measure visible ink, rather than comparing the 20dp vector box to the switch box. */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun trailingArrowDropdownAndSwitchHaveTheSameVisibleRightEdge() {
        val bounds = mutableMapOf<String, Rect>()
        fun position(name: String) = Modifier.fillMaxWidth().onGloballyPositioned { bounds[name] = it.boundsInRoot() }
        withContent({
            Column(Modifier.background(ComposeColor.White)) {
                EtaArrowPreference("Arrow", modifier = position("arrow"), onClick = {})
                EtaDropdownPreference("Options", listOf(top.yukonga.miuix.kmp.basic.DropdownItem(text = "One")),
                    selectedIndex = 0, modifier = position("dropdown"), onSelectedIndexChange = {})
                EtaSwitchPreference("Switch", checked = true, onCheckedChange = {}, modifier = position("switch"))
            }
        }) { view ->
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            try {
                view.draw(Canvas(bitmap))
                // Only the trailing area is examined. The short labels don't reach this area;
                // use a region at least 8px away from the row boundary to exclude corner/edge effects.
                fun rightInk(name: String): Int {
                    val row = requireNotNull(bounds[name])
                    val x0 = (row.right - 76).toInt().coerceAtLeast(0)
                    val x1 = (row.right - 8).toInt().coerceAtMost(bitmap.width - 1)
                    val y0 = (row.top + 8).toInt().coerceAtLeast(0)
                    val y1 = (row.bottom - 8).toInt().coerceAtMost(bitmap.height - 1)
                    for (x in x1 downTo x0) for (y in y0..y1) {
                        val p = bitmap.getPixel(x, y)
                        val contrast = 765 - Color.red(p) - Color.green(p) - Color.blue(p)
                        if (Color.alpha(p) > 200 && contrast > 55) return x
                    }
                    error("No visible trailing ink for $name in $row")
                }
                val edges = listOf("arrow", "dropdown", "switch").map(::rightInk)
                val out = File("build/reports/eta-stage2/edges38-right.png")
                requireNotNull(out.parentFile).mkdirs()
                out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                val switchEdge = edges.last()
                assertTrue("arrow/dropdown/switch right ink edges: $edges", edges.all { abs(it - switchEdge) <= 2 })
            } finally { bitmap.recycle() }
        }
    }

    private fun descendants(node: SemanticsNode): List<SemanticsNode> =
        listOf(node) + node.children.flatMap(::descendants)

    private fun withContent(content: @Composable () -> Unit, verify: (ComposeView) -> Unit) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val view = ComposeView(controller.get())
        try {
            controller.get().setContentView(view)
            view.setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    top.yukonga.miuix.kmp.theme.MiuixTheme { content() }
                }
            }
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            view.measure(View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.AT_MOST))
            view.layout(0, 0, 320, view.measuredHeight)
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            verify(view)
        } finally {
            view.disposeComposition()
            controller.pause().stop().destroy()
        }
    }
}
