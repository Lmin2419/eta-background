package io.github.mangi.eta

import android.app.Instrumentation
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import io.github.mangi.eta.agent.voice.AssistantSpeechForeground
import io.github.mangi.eta.agent.voice.EtaAssistantOverlayService
import io.github.mangi.eta.agent.voice.SpeechPcmOutput
import io.github.mangi.eta.agent.voice.SpeechRecorder
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.atomic.AtomicInteger

/**
 * AndroidTest only. Do not open a test activity, activate a session, inject an
 * assistant intent, change settings or touch any account. Wait for the real
 * overlay on an empty hosted emulator. No microphone data ever leaves memory.
 */
internal fun Instrumentation.powerAudio42() {
    val app = targetContext
    check(BuildConfig.DEBUG && Build.VERSION.SDK_INT == 37 && Build.MODEL.contains("sdk"))
    check(app.packageName == "io.github.mangi.etax")
    fun mark(value: String) = sendStatus(1, Bundle().apply { putString("audio42", value) })
    val type = EtaAssistantOverlayService::class.java
    val instance = type.getDeclaredField("activeService").also { it.isAccessible = true }
    val window = type.getDeclaredField("windowView").also { it.isAccessible = true }
    var service: EtaAssistantOverlayService? = null
    check(instance.get(null) == null)
    app.filesDir.resolve("audio42.ready").writeText("ready")
    val end = SystemClock.uptimeMillis() + 30_000
    while (service == null && SystemClock.uptimeMillis() < end) {
        runOnMainSync {
            val active = instance.get(null) as? EtaAssistantOverlayService
            if (active != null && (window.get(active) as? View)?.isShown == true) service = active
        }
        SystemClock.sleep(100)
    }
    val overlay = checkNotNull(service)
    mark("overlay")
    SystemClock.sleep(1000)
    // Cancel automatic ASR only after this real entry is visible. Exercise the
    // actual offline Android recorder/output with no cloud model or credential.
    runOnMainSync { type.getDeclaredMethod("cancelSpeech").also { it.isAccessible = true }.invoke(overlay) }
    SystemClock.sleep(900)
    val foreground = AssistantSpeechForeground(overlay)
    val recorder = SpeechRecorder()
    val frames = AtomicInteger()
    try {
        check((window.get(overlay) as? View)?.isShown == true)
        foreground.recording()
        mark("recording-service")
        runBlocking {
            withTimeout(8000L) {
                recorder.record(onReady = { mark("microphone-ready") }, onLevel = {
                    if (frames.incrementAndGet() >= 3) recorder.finish()
                })
            }
        }
        check(frames.get() >= 3)
        mark("pcm-in-frames=" + frames.get())
    } finally {
        recorder.cancel()
        foreground.stop()
    }
    try {
        check((window.get(overlay) as? View)?.isShown == true)
        foreground.playback()
        mark("playback-service")
        val output = SpeechPcmOutput()
        try {
            val framesOut = 4800
            // Synthetic silence at the production sample rate, never mic playback.
            output.write(ByteArray(framesOut * 2))
            output.finish()
            val stop = SystemClock.uptimeMillis() + 6000
            while (!output.drained() && SystemClock.uptimeMillis() < stop) SystemClock.sleep(50)
            check(output.drained() && output.position() >= framesOut)
            mark("pcm-out-frames=" + output.position())
        } finally {
            output.close()
        }
    } finally {
        foreground.stop()
        EtaAssistantOverlayService.dismiss(app)
    }
}
