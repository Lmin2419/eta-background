package io.github.mangi.eta

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.app.hub.SidebarConversation
import io.github.mangi.eta.ui.components.*
import io.github.mangi.eta.ui.model.*
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w360dp-h320dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MotionScenes37_3Test {
    @org.junit.Before fun init() = io.github.mangi.eta.ui.app.DeviceModeScreens.initEnvironment()
    @org.junit.After fun drain() = flushMainLooperAfterTest()

    @Test fun realChatRows() {
        for (dark in listOf(false, true)) {
            val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
            var scene by mutableIntStateOf(1)
            var stage by mutableIntStateOf(-1)
            val draft = DraftAnchor().apply { origin = Rect(24f, 222f, 260f, 256f) }
            val rows = List(18) {
                ConversationSummaryUi("row-$it", "第 ${it + 1} 天的散步记录", "", "", mode = ConversationModeUi.Chat)
            }
            var visible by mutableStateOf(rows)
            var image: Bitmap? = null
            val panel = Stage3TestPanel(host.get(), dark, reduceMotion = false) {
                @Composable fun message(m: AgentChatMessageUi, sent: Boolean = false) =
                    ChatMessageItem(m, {}, {}, {}, false, sentFromComposer = sent, showCopyAction = false)
                Column(Modifier.fillMaxSize().padding(vertical = 12.dp)) {
                    when (scene) {
                        1 -> message(AgentMessageUi("stream", "散步路线\n\n" +
                            "沿着河岸向东，走过白色石桥。桥下有小路通往湖边，在榕树下可以看到对岸的灯。"
                                .take(3 * (stage + 1)), isStreaming = true))
                        2 -> {
                            ThinkingRow(ThinkingMessageUi("plan",
                                "核对桥的位置和沿河步道。\n\n沿东岸走可以避开施工路段。\n\n终点选在湖边。", stage < 0), null)
                            message(AgentMessageUi("answer", "从桥头出发，沿东岸走到湖边。"))
                        }
                        3 -> CompositionLocalProvider(LocalDraftAnchor provides draft) {
                            message(AgentMessageUi("question", "今天要去哪里？"))
                            if (stage >= 0) message(UserMessageUi("sent", "带我去看湖边的落日。"), true)
                        }
                        4 -> LazyColumn {
                            items(visible, key = { it.id }) { row ->
                                Box(etaAnimateItem()) { SidebarConversation(row) {} }
                            }
                        }
                        5 -> HeroZoomableImageCanvas(
                            checkNotNull(image).asImageBitmap(), { stage.coerceAtLeast(0) / 11f }, false,
                            Rect(18f, 20f, 106f, 108f), 12f, true, {}, {}, "查看", {},
                        )
                    }
                }
            }
            try {
                for (part in 1..5) {
                    stage = -1
                    scene = part
                    panel.advance(30)
                    val frame = panel.bitmap()
                    val sheet = Bitmap.createBitmap(frame.width * 4, frame.height * 3, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(sheet)
                    repeat(12) { i ->
                        stage = i
                        if (part == 4) {
                            if (i < 10) visible = visible.filterNot { it == rows[i] }
                            if (i == 5) visible = listOf(rows[3]) + visible
                        }
                        panel.advance(if (part == 1) 6 else 2)
                        frame.eraseColor(if (dark) 0xff171717.toInt() else 0xfffaf9f7.toInt())
                        panel.draw(frame)
                        canvas.drawBitmap(frame, (i % 4 * frame.width).toFloat(), (i / 4 * frame.height).toFloat(), null)
                    }
                    if (part == 4) {
                        assertEquals(listOf(rows[3]) + rows.drop(10), visible)
                        image = frame.copy(Bitmap.Config.ARGB_8888, false)
                    }
                    val file = File("build/reports/eta-stage3/motion/37-3-$part-$dark.png")
                    file.parentFile.mkdirs()
                    file.outputStream().use { assertTrue(sheet.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                    sheet.recycle()
                    frame.recycle()
                }
            } finally {
                panel.close()
                image?.recycle()
                host.pause().stop().destroy()
            }
        }
    }
}
