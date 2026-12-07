package io.github.mangi.eta.agent.voice

import android.speech.SpeechRecognizer
import io.github.mangi.eta.agent.voice.SystemSpeechProbe.Outcome
import org.junit.Assert.assertEquals
import org.junit.Test

/** 设置页「检测识别服务」：错误码归类和复制出来的报告。 */
class SystemSpeechProbeTest {
    @Test
    fun errorCodesGroupByWhatTheUserCanDo() {
        // 已经在听、只是没听到话：服务能用。
        assertEquals(Outcome.Ready, SystemSpeechProbe.outcomeOf(SpeechRecognizer.ERROR_NO_MATCH))
        assertEquals(Outcome.Ready, SystemSpeechProbe.outcomeOf(SpeechRecognizer.ERROR_SPEECH_TIMEOUT))
        assertEquals(Outcome.Refused, SystemSpeechProbe.outcomeOf(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS))
        assertEquals(Outcome.Busy, SystemSpeechProbe.outcomeOf(SpeechRecognizer.ERROR_RECOGNIZER_BUSY))
        assertEquals(Outcome.Language, SystemSpeechProbe.outcomeOf(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE))
        assertEquals(Outcome.Network, SystemSpeechProbe.outcomeOf(SpeechRecognizer.ERROR_NETWORK_TIMEOUT))
        assertEquals(Outcome.Audio, SystemSpeechProbe.outcomeOf(SpeechRecognizer.ERROR_AUDIO))
        assertEquals(Outcome.Failed, SystemSpeechProbe.outcomeOf(SpeechRecognizer.ERROR_CLIENT))
        assertEquals(Outcome.Failed, SystemSpeechProbe.outcomeOf(SpeechRecognizer.ERROR_SERVER_DISCONNECTED))
        assertEquals(Outcome.Failed, SystemSpeechProbe.outcomeOf(42))
    }

    @Test
    fun reportTextListsEveryServiceWithItsCode() {
        val report = SystemSpeechProbe.Report(
            device = "OPPO PKH110 · Android 15 (35)",
            micGranted = true,
            defaultService = "io.github.mangi.etax/io.github.mangi.eta.agent.voice.EtaRecognitionService",
            dialogApps = emptyList(),
            results = listOf(
                SystemSpeechProbe.Result("小布助手", "com.heytap.speechassist/.Asr", system = true, outcome = Outcome.Refused, code = 9, elapsedMs = 320),
                SystemSpeechProbe.Result(SystemSpeechProbe.ON_DEVICE, null, system = false, outcome = Outcome.Silent, code = null, elapsedMs = 5000),
            ),
        )
        assertEquals(
            """
            OPPO PKH110 · Android 15 (35)
            mic=granted
            default=io.github.mangi.etax/io.github.mangi.eta.agent.voice.EtaRecognitionService
            dialog=-
            - 小布助手 [com.heytap.speechassist/.Asr] system: Refused code=9 320ms
            - on_device: Silent 5000ms
            """.trimIndent(),
            report.text(),
        )
        assertEquals("x\nmic=denied\ndefault=-\ndialog=-\nservices=none", SystemSpeechProbe.Report("x", false, null, emptyList(), emptyList()).text())
    }
}
