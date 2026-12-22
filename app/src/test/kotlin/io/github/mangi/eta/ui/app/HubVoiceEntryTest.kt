package io.github.mangi.eta.ui.app

import android.app.Application
import android.view.PixelCopy
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.data.repository.SpeechSettingsRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HubVoiceEntryTest {
    @Test fun enabledMicRequestsPermissionOnlyAfterTheHomeButtonIsTapped() {
        DeviceModeScreens.initEnvironment()
        val context = RuntimeEnvironment.getApplication()
        val shadow = org.robolectric.Shadows.shadowOf(context)
        shadow.declareActionUnbindable(io.github.mangi.eta.agent.runtime.AgentRuntimeWire.ACTION_BIND)
        shadow.denyPermissions(android.Manifest.permission.RECORD_AUDIO)
        context.getSharedPreferences("eta_hub", android.content.Context.MODE_PRIVATE).edit()
            .putBoolean(io.github.mangi.eta.ui.app.hub.Onboarding.PREF_SEEN, true).remove("left_at").remove("left_in_chat").commit()
        val requests = mutableListOf<String>()
        val owner = object : androidx.activity.result.ActivityResultRegistryOwner {
            override val activityResultRegistry = object : androidx.activity.result.ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: androidx.activity.result.contract.ActivityResultContract<I, O>,
                    input: I, options: androidx.core.app.ActivityOptionsCompat?) {
                    if (contract is androidx.activity.result.contract.ActivityResultContracts.RequestPermission) requests += input as String
                }
            }
        }
        val original = runBlocking { SpeechSettingsRepository.settings() }
        try {
            runBlocking { SpeechSettingsRepository.save(original.copy(recognitionEnabled = true)) }
            DeviceModeScreens.capture("voice-entry-permission", deviceMode = false, act = { panel ->
                val label = context.getString(R.string.hub_compose_voice)
                // Two phases with their own budgets: under CI load the tap can land late, and the
                // conversation it creates is written on a background thread before dictation starts.
                fun waitUntil(seconds: Long, done: () -> Boolean): Boolean {
                    val deadline = System.nanoTime() + seconds * 1_000_000_000L
                    while (!done()) {
                        if (System.nanoTime() > deadline) return false
                        panel.advance(5)
                        Thread.sleep(10)
                    }
                    return true
                }
                var button: androidx.compose.ui.semantics.SemanticsNode? = null
                org.junit.Assert.assertTrue("voice button never appeared", waitUntil(45) {
                    button = panel.nodes().firstOrNull {
                        label in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() ||
                            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { t -> t.text == label }
                    }
                    button != null
                })
                assertEquals(emptyList<String>(), requests)
                panel.click(button!!)
                org.junit.Assert.assertTrue("tap did not request the microphone; on screen: " + (if (waitUntil(45) { requests.isNotEmpty() }) "" else
                    panel.nodes().flatMap { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                        n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }.filter { it.isNotBlank() }.joinToString(" / ")), requests.isNotEmpty())
                panel.advance(20)
                assertEquals(listOf(android.Manifest.permission.RECORD_AUDIO), requests)
            }) {
                val window = LocalWindowInfo.current
                val focused = remember(window) { object : WindowInfo by window { override val isWindowFocused: Boolean get() = true } }
                CompositionLocalProvider(LocalWindowInfo provides focused,
                    androidx.activity.compose.LocalActivityResultRegistryOwner provides owner) { AgentAppRoot() }
            }
        } finally {
            runBlocking { SpeechSettingsRepository.save(original) }
        }
    }

    @Test fun rootMicrophoneOpensRecognitionSetupWhenDictationIsOff() {
        DeviceModeScreens.initEnvironment()
        val context = RuntimeEnvironment.getApplication()
        org.robolectric.Shadows.shadowOf(context).declareActionUnbindable(io.github.mangi.eta.agent.runtime.AgentRuntimeWire.ACTION_BIND)
        val original = runBlocking { SpeechSettingsRepository.settings() }
        try {
            runBlocking { SpeechSettingsRepository.save(original.copy(recognitionEnabled = false)) }
            for ((name, dark, scale) in listOf(Triple("light", false, 1f), Triple("dark", true, 1f), Triple("font200", false, 2f))) {
                context.getSharedPreferences("eta_hub", android.content.Context.MODE_PRIVATE).edit()
                    .putBoolean(io.github.mangi.eta.ui.app.hub.Onboarding.PREF_SEEN, true)
                    .remove("left_at").remove("left_in_chat").commit()
                val shot = DeviceModeScreens.capture("voice-entry-" + name, dark = dark, fontScale = scale, deviceMode = false, act = { panel ->
                    fun awaitLabel(label: String, click: Boolean) {
                        val deadline = System.nanoTime() + 10_000_000_000L
                        while (System.nanoTime() < deadline) {
                            panel.advance(5)
                            val node = panel.nodes().firstOrNull { n ->
                                n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } ||
                                    label in n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                            }
                            if (node != null) {
                                if (click) panel.click(node)
                                return
                            }
                            Thread.sleep(10)
                        }
                        throw AssertionError("Missing app screen action: " + label)
                    }
                    awaitLabel(context.getString(R.string.hub_compose_voice), true)
                    awaitLabel(context.getString(R.string.speech_recognition_title), false)
                }) {
                    val window = LocalWindowInfo.current
                    val focused = remember(window) { object : WindowInfo by window { override val isWindowFocused: Boolean get() = true } }
                    CompositionLocalProvider(LocalWindowInfo provides focused) { AgentAppRoot() }
                }
                assertEquals(PixelCopy.SUCCESS, shot.result)
            }
        } finally {
            runBlocking { SpeechSettingsRepository.save(original) }
        }
    }
}
