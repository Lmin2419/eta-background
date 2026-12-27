package io.github.mangi.eta.agent.voice

import io.github.mangi.eta.testing.awaitUntil
import android.app.Application
import android.os.Looper
import io.github.mangi.eta.core.AppStrings
import io.github.mangi.eta.data.model.SpeechCredentials
import io.github.mangi.eta.data.model.SpeechSettings
import io.github.mangi.eta.data.model.TtsProvider
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN")
class StreamSpeech38Test {
    @Before fun bindCurrentLanguage() {
        // This fixture uses Application, so EtaApp does not bind the current sandbox's resources.
        AppStrings.init(RuntimeEnvironment.getApplication())
    }

    @After fun clearLanguage() {
        AppStrings.resetForTest()
    }

    @Test fun everyPrefixOfMarkdownOmitsDestinationsAndCells() {
        val parts = SpokenSentences()
        val input = "出发。\n```txt\nhidden。\n```\n\n| 时间 | 地点 |\n| --- | --- |\n| hidden | hidden |\n\n" +
            "参看[hidden](https://example.invalid/hidden)。还有 `hidden`。https://example.invalid/test?hidden\n结束"
        val result = buildList {
            for (i in 1..input.length) addAll(parts.feed(input.take(i), final = false))
            addAll(parts.feed(input, final = true))
        }
        val read = result.joinToString("") { it.text }
        assertTrue(read, listOf("出发", "代码", "链接", "表", "结束").all { it in read })
        assertFalse(read, listOf("hidden", "example", "invalid", "时间", "地点").any { it in read })
        assertTrue(result.zipWithNext().all { (a,b) -> a.end <= b.start })
        assertTrue(parts.feed(input, true).isEmpty())
    }

    @Test fun completeSentencesOnlyAndNoReplayOnRewrites() {
        val parts = SpokenSentences()
        assertTrue(parts.feed("Wait 2.5", false).isEmpty())
        assertEquals("Wait 2.5 minutes.", parts.feed("Wait 2.5 minutes. Next", false).single().text)
        assertTrue(parts.feed("Wait 2.5 minutes. Next", false).isEmpty())
        assertTrue(parts.feed("Changed.", true).isEmpty())
    }

    @Test fun tenAnswersShareOneOutputPerTurnAndStopAcceptingOldUpdates() {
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
            awaitUntil(until, { predicate() }) { shadowOf(Looper.getMainLooper()).idle() }
            assertTrue(player.state.value.toString(), predicate())
        }
        try {
            repeat(10) { turn ->
                val reading = player.readAsWritten("turn-$turn", SpeechSettings(tts = TtsProvider.QWEN),
                    SpeechCredentials(qwenTts = "fixture")) { finished++ }
                reading.update("上午。下午", false)
                waitFor { spoken.lastOrNull() == turn + 1 && player.state.value.sentence != null }
                assertEquals("上午。", player.state.value.sentence?.text)
                reading.update("上午。下午。", false)
                reading.update("上午。下午。", true)
                waitFor { finished == turn + 1 }
                reading.update("上午。下午。无效。", true)
                assertEquals(turn + 1, outputs)
                assertEquals(listOf("上午。", "下午。"), received.takeLast(2))
                assertEquals((turn + 1) * 2, received.size)
            }
        } finally { player.stop(); scope.cancel() }
    }

    @Test fun firstOutputRelativeToScriptedRecognitionAndReply() {
        val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
        val first = java.util.concurrent.atomic.AtomicLong()
        val config = SpeechSettings(tts = TtsProvider.QWEN)
        val credentials = SpeechCredentials(qwenTts = "fixture")
        val controller = SpeechPlaybackController(RuntimeEnvironment.getApplication(), scope, streamSynthesize = null,
            synthesize = { _, _, _, emit -> emit(ByteArray(4)) },
            createOutput = {
                object : SpeechAudioOutput {
                    override fun write(bytes: ByteArray) { first.compareAndSet(0L, System.nanoTime()) }
                    override fun finish() = Unit
                    override fun drained() = true
                    override fun close() = Unit
                }
            },
        )
        fun elapsed(streaming: Boolean): Long {
            controller.stop()
            first.set(0L)
            val start = System.nanoTime()
            fun advanceTo(ms: Long) {
                // 只在预设的语音事件点推进输入，等待期间继续处理播放更新。
                val eventAt = start + ms * 1_000_000L
                check(awaitUntil(start + 6_000_000_000L, { System.nanoTime() >= eventAt }) {
                    shadowOf(Looper.getMainLooper()).idle()
                })
            }
            // 识别结果 100 ms，首句 300 ms，完整回答 1200 ms。只量假输出首次写入。
            advanceTo(100)
            val reading = if (streaming) controller.readAsWritten("answer", config, credentials) else null
            advanceTo(300)
            reading?.update("上午。", false)
            advanceTo(1200)
            if (reading != null) reading.update("上午。下午。", true)
            else controller.speak("answer", "上午。下午。", config, credentials)
            awaitUntil(start + 6_000_000_000L, { first.get() != 0L }) {
                shadowOf(Looper.getMainLooper()).idle()
            }
            assertTrue(first.get() >= start)
            return (first.get() - start) / 1_000_000
        }
        try {
            val before = elapsed(false)
            val after = elapsed(true)
            println("voice38 fake first output: $before -> $after ms")
        } finally { controller.stop(); scope.cancel() }
    }
}
