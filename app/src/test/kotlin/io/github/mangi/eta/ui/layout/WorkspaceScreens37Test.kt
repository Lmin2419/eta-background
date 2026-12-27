package io.github.mangi.eta.ui.layout

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.app.hub.*
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.components.Stage3TestPanel
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w1100dp-h820dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WorkspaceScreens37Test {
    @Test fun resizeWithoutReplacingEditorOrLosingListIndex() {
        val width = mutableIntStateOf(750)
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val rows = LazyListState(4, 8)
        val actions = ChatHubActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
        val tabs = HubBar.tabs(HubBar.defaults())
        val panel = Stage3TestPanel(host.get()) {
            Box(Modifier.width(width.intValue.dp).fillMaxHeight()) {
                AdaptiveWorkspace(WorkspacePage.Chat, tabs, HubTab.Chat, {}, HubBadges(), list = {
                    WorkspaceList(R.string.conversation_pane_recent, rows) {
                        items(36) { i -> WorkspaceLink("旅行日记 · 第 ${i+1} 天", EtaSymbols.Chat, i == 6) {} }
                    }
                }) {
                    MainHub(HubTab.Chat, {}, HubBadges(), tabs) { PangHome("PANG", actions) }
                }
            }
        }
        fun field() = panel.nodes().single { it.config.getOrNull(SemanticsActions.SetText) != null }
        try {
            panel.advance(24)
            val editor = panel.nodes().single { it.config.getOrNull(SemanticsActions.SetText) != null }
            val draft = "把这周的照片整理成旅行日记"
            assertTrue(editor.config[SemanticsActions.SetText].action!!(AnnotatedString(draft)))
            panel.advance(4)
            assertTrue(field().config[SemanticsActions.SetSelection].action!!(3, 3, false))
            val cover = listOf(411, 600, 750, 840, 1100)
            val sequence = cover + List(10) { listOf(411,750) }.flatten()
            for ((index, dp) in sequence.withIndex()) {
                width.intValue = dp
                panel.advance(5)
                val sizes = PaneSizes.at(dp, 312)
                val tags = panel.nodes().mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }
                assertEquals(dp >= 600, "workspace-list" in tags)
                assertEquals(dp >= 840, "workspace-rail" in tags)
                val detail = panel.nodes().single { it.config.getOrNull(SemanticsProperties.TestTag) == "workspace-detail" }
                assertEquals(dp - sizes.reserved.toFloat(), detail.boundsInRoot.width, 1f)
                assertEquals(draft, field().config[SemanticsProperties.EditableText].text)
                assertEquals(TextRange(3), field().config[SemanticsProperties.TextSelectionRange])
                // 模型名再短，发送键也贴着输入卡右边。
                fun edge(tag: String) = panel.nodes().single { it.config.getOrNull(SemanticsProperties.TestTag) == tag }.boundsInRoot.right
                assertTrue(edge("home-composer") - edge("home-composer-send") in 0f..12f)
                assertEquals(4, rows.firstVisibleItemIndex)
                if (index < cover.size) {
                    val bitmap = panel.bitmap()
                    panel.draw(bitmap)
                    val crop = Bitmap.createBitmap(bitmap, 0, 0, dp.coerceAtMost(bitmap.width), bitmap.height)
                    val image = File("build/reports/eta-stage3/workspace-$dp.png")
                    image.parentFile.mkdirs()
                    image.outputStream().use { assertTrue(crop.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                    crop.recycle()
                    if (crop !== bitmap) bitmap.recycle()
                }
            }
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }
}
