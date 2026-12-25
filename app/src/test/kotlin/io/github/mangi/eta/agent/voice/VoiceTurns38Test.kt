package io.github.mangi.eta.agent.voice

import android.app.Application
import android.os.Looper
import io.github.mangi.eta.data.model.SpeechCredentials
import io.github.mangi.eta.data.model.SpeechSettings
import io.github.mangi.eta.data.model.TtsProvider
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN")
class VoiceTurns38Test {
    @Test fun tenCompleteTurnsAndTwentyInterruptions() {
        val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
        var outputs = 0
        val received = CopyOnWriteArrayList<String>()
        val spoken = CopyOnWriteArrayList<Int>()
        var finished = 0
        val player = SpeechPlaybackController(RuntimeEnvironment.getApplication(), scope,
            streamSynthesize = null,
            synthesize = { _, _, text, callback -> received += text; callback(ByteArray(4)) },
            createOutput = {
                val id = ++outputs
                object : SpeechAudioOutput {
                    override fun write(bytes: ByteArray) { spoken += id }
                    override fun finish() = Unit
                    override fun drained() = true
                    override fun close() = Unit
                }
            },
        )
        fun waitFor(predicate: () -> Boolean) {
            val until = System.nanoTime() + 5_000_000_000L
            while (!predicate() && System.nanoTime() < until) {
                shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(1)
            }
            assertTrue(player.state.value.toString(), predicate())
        }
        try {
            var interrupts = 0
            val canceled = mutableSetOf<Int>()
            val script = ArrayDeque(List(10) { "帮我查第${it + 1}趟车" })
            repeat(10) { turn ->
                repeat(2) { attempt ->
                    val reading = player.readAsWritten("partial-$turn-$attempt", SpeechSettings(tts = TtsProvider.QWEN),
                        SpeechCredentials(qwenTts = "fixture")) { fail("interrupted answer completed") }
                    reading.update("等一下。", false)
                    val output = turn * 3 + attempt + 1
                    waitFor { spoken.lastOrNull() == output && player.state.value.sentence != null }
                    val gate = VoiceInterruptGate()
                    repeat(8) {
                        if (gate.accept(.24f)) {
                            interrupts++
                            reading.cancel()
                            canceled += output
                        }
                    }
                    reading.update("等一下。旧答案。", true)
                    assertNull(player.state.value.messageId)
                }
                val recognition = script.removeFirst()
                assertEquals(VoiceConversation.Reply.Ask, VoiceConversation.reply(recognition))
                val reading = player.readAsWritten("turn-$turn", SpeechSettings(tts = TtsProvider.QWEN),
                    SpeechCredentials(qwenTts = "fixture")) { finished++ }
                reading.update("上午。下午", false)
                waitFor { spoken.lastOrNull() == (turn + 1) * 3 && player.state.value.sentence != null }
                assertEquals("上午。", player.state.value.sentence?.text)
                reading.update("上午。下午。", false)
                reading.update("上午。下午。", true)
                waitFor { finished == turn + 1 }
                reading.update("上午。下午。无效。", true)
                assertEquals((turn + 1) * 3, outputs)
                assertEquals(listOf("上午。", "下午。"), received.takeLast(2))
                assertEquals((turn + 1) * 4, received.size)
            }
            assertEquals(10, finished)
            assertEquals(20, interrupts)
            assertEquals(20, canceled.size)
            assertTrue(script.isEmpty())
            assertFalse(received.any { "旧答案" in it })
        } finally { player.stop(); scope.cancel() }
    }

}
