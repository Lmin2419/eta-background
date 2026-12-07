package io.github.mangi.eta.ui.voice

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import io.github.mangi.eta.agent.voice.SystemSpeechProbe
import io.github.mangi.eta.agent.voice.SystemSpeechProbe.Outcome
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.ui.components.Stage3TestPanel
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 「检测识别服务」结果框的截图。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "b+zh+Hans-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SystemSpeechProbeRenderTest {
    @Before fun init() { SettingsDataStore.init(RuntimeEnvironment.getApplication()) }

    private fun render(name: String, report: SystemSpeechProbe.Report) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val shown = mutableStateOf<SystemSpeechProbe.Report?>(null)
        val panel = Stage3TestPanel(controller.get()) {
            top.yukonga.miuix.kmp.basic.Scaffold {
                SystemSpeechProbeDialog(shown.value, selected = "", onSelect = {}, onDismiss = {})
            }
        }
        try {
            panel.advance(10)
            shown.value = report
            panel.advance(60)
            panel.capture(name)
        } finally {
            panel.close()
            controller.pause().stop().destroy()
        }
    }

    @Test fun mixedResults() = render("speech-probe-mixed", SystemSpeechProbe.Report(
        device = "OPPO PKH110 · Android 15 (35)", micGranted = true, defaultService = null, dialogApps = emptyList(),
        results = listOf(
            SystemSpeechProbe.Result("小布助手", "com.heytap.speechassist/.Asr", true, Outcome.Refused, 9, 320),
            SystemSpeechProbe.Result("讯飞输入法", "com.iflytek.inputmethod/.Asr", false, Outcome.Ready, null, 640),
            SystemSpeechProbe.Result(SystemSpeechProbe.ON_DEVICE, null, false, Outcome.Silent, null, 5000),
        ),
    ))

    @Test fun nothingWorks() = render("speech-probe-none", SystemSpeechProbe.Report(
        device = "Xiaomi 24129PN74C · Android 15 (35)", micGranted = true, defaultService = null, dialogApps = emptyList(),
        results = listOf(
            SystemSpeechProbe.Result("小爱同学", "com.miui.voiceassist/.Asr", true, Outcome.Failed, 5, 180),
        ),
    ))
}
