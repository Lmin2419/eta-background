package io.github.mangi.eta.ui.components

import android.app.Application
import android.os.SystemClock
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import io.github.mangi.eta.agent.overlay.AgentOverlayGlow
import io.github.mangi.eta.agent.overlay.AgentOverlayState
import io.github.mangi.eta.agent.overlay.ScreenCornerRadii
import io.github.mangi.eta.data.repository.SpeechSettingsRepository
import io.github.mangi.eta.testing.awaitFor
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.ThinkingMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h896dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LoopRedrawTest {
    @Test
    fun fiveSecondsOfWindowDraws() {
        DeviceModeScreens.initEnvironment()
        val page = mutableStateOf("idle")
        val text = mutableStateOf("第一行")
        // 顶栏、朗读和输入框各自从存储里读语音设置，每处读完会重画一次，慢机器上可能晚到。
        // 页面开好后再读一次，排在它们后面：这次读到了，前面的也都到了。
        val readSettings = mutableStateOf(false)
        val settingsRead = mutableStateOf(false)
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(controller.get(), reduceMotion = false, blur = false) {
            LaunchedEffect(readSettings.value) {
                if (readSettings.value) {
                    SpeechSettingsRepository.settingsFlow().first()
                    settingsRead.value = true
                }
            }
            when (page.value) {
                "glow" -> AgentOverlayGlow(AgentOverlayState(), ScreenCornerRadii(30f, 30f, 30f, 30f))
                "skeleton" -> EtaSkeletonChat()
                else -> {
                    val message = when (page.value) {
                        "thinking" -> ThinkingMessageUi("t", "先核对时间。", isStreaming = true)
                        "streaming" -> AgentMessageUi("a", text.value, isStreaming = true)
                        else -> AgentMessageUi("a", text.value)
                    }
                    DeviceModeScreens.Home(listOf(UserMessageUi("u", "整理记录"), message), "笔记",
                        streaming = page.value != "idle")
                }
            }
        }
        try {
            panel.advance(30)
            readSettings.value = true
            assertTrue("voice settings never loaded", awaitFor(30_000, { settingsRead.value }) { panel.advance() })
            val window = shadowOf(panel.root() as View)
            var before = panel.bitmap()
            var after = panel.bitmap()
            val counts = linkedMapOf<String, Int>()
            for (scene in listOf("idle", "thinking", "streaming", "glow", "skeleton")) {
                page.value = scene
                panel.advance(100)
                panel.draw(before)
                panel.advance(5)
                var draws = 0
                var changed = 0
                before.eraseColor(0)
                panel.draw(before)
                val start = SystemClock.uptimeMillis() * 1_000_000L
                var frame = 0
                while (frame < 300) {
                    window.clearWasInvalidated()
                    if (scene == "streaming" && frame % 8 == 0) text.value += "字"
                    frame++
                    panel.advanceAt(start + frame * 1_000_000_000L / 60)
                    if (window.wasInvalidated()) draws++
                    after.eraseColor(0)
                    panel.draw(after)
                    if (!after.sameAs(before)) changed++
                    val swap = before
                    before = after
                    after = swap
                }
                counts[scene] = draws
                println("Scene $scene, frames=$frame, draws=$draws, changed=$changed")
            }
            before.recycle()
            after.recycle()
            println("Window draws in 5 s: $counts")
            assertTrue("idle draws: $counts", counts.getValue("idle") == 0)
            for (scene in listOf("glow", "skeleton")) {
                assertTrue("$scene draws: $counts", counts.getValue(scene) in 100..155)
            }
        } finally {
            panel.close()
            controller.pause().stop().destroy()
        }
    }
}
