package io.github.mangi.eta.agent.voice

import android.os.Build
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

/** 音量只触发候选信号，不能用来决定是否结束播放。 */
internal class VoiceInterruptGate {
    private var above = 0
    private var floor = .008f
    private var fired = false
    fun accept(level: Float): Boolean {
        if (fired) return false
        if (level > maxOf(.035f, floor * 3f)) {
            above++
        } else {
            floor += .12f * (level - floor)
            above = 0
        }
        if (above < 3) return false
        fired = true
        return true
    }
}

/** 每帧 20ms。先让回声消除器适应，再暂停当前音轨，等残响消退后验声。 */
internal class VoicePauseProbe(private val player: SpeechAudioOutput) : AutoCloseable {
    private var gate = VoiceInterruptGate()
    private var settle = 15
    private var paused = false
    private var frames = 0
    private var voiced = 0
    private var minimum = Float.MAX_VALUE
    private var maximum = 0f
    private var shortest = Int.MAX_VALUE
    private var longest = 0

    fun observe(level: Float, period: () -> Int): Boolean {
        if (!paused) {
            // 通知开始播放时，第一包音频可能仍在填充音轨。只从实际出声开始计时。
            if (player.position() <= 0L) return false
            if (settle > 0) { settle--; return false }
            if (!gate.accept(level)) return false
            gate = VoiceInterruptGate()
            if (period() == 0 || !player.pauseForSpeech()) return false
            paused = true
            frames = 0
            voiced = 0
            minimum = Float.MAX_VALUE
            maximum = 0f
            shortest = Int.MAX_VALUE
            longest = 0
            return false
        }
        if (++frames <= 2) return false
        val pitch = if (level >= .022f) period() else 0
        if (pitch > 0) {
            voiced++
            minimum = minOf(minimum, level)
            maximum = maxOf(maximum, level)
            shortest = minOf(shortest, pitch)
            longest = maxOf(longest, pitch)
        }
        // 排除短促响声、宽带噪声和恒定的提示音。3 + 2 + 4 帧内做决定。
        if (frames < 6) return false
        if (voiced >= 3 && pitch > 0 && level >= maximum * .55f &&
            (maximum >= minimum * 1.08f || longest >= shortest * 1.05f)) return true
        close()
        return false
    }

    override fun close() {
        if (paused) {
            paused = false
            settle = 10
            player.resumeAfterSpeech()
        }
    }
}

/** 在当前帧内寻找 75–375 Hz 的有声周期。拒绝直流偏移、无周期噪声和高频尖响。 */
internal fun voicePeriod(samples: ShortArray, count: Int): Int {
    if (count < SpeechRecorder.RATE / 50) return 0
    var sum = 0.0
    var crossings = 0
    for (i in 0 until count) {
        sum += samples[i]
        if (i > 0 && (samples[i] < 0) != (samples[i - 1] < 0)) crossings++
    }
    if (crossings !in 2..count / 5) return 0
    val mean = sum / count
    var best = .6
    var period = 0
    for (lag in SpeechRecorder.RATE / 375..SpeechRecorder.RATE / 75) {
        var left = 0.0
        var right = 0.0
        var product = 0.0
        for (i in lag until count) {
            val a = samples[i] - mean
            val b = samples[i - lag] - mean
            left += a * a
            right += b * b
            product += a * b
        }
        if (left == 0.0 || right == 0.0) continue
        val correlation = product / sqrt(left * right)
        if (correlation > best) {
            best = correlation
            period = lag
        }
    }
    return period
}

internal class VoiceInterrupt(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)

    private fun loudSpeaker(): Boolean {
        val personal = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                (Build.VERSION.SDK_INT >= 31 && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
        }
        return !personal && audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 5 >=
            audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) * 4
    }

    fun supported(): Boolean =
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED &&
            AcousticEchoCanceler.isAvailable() && !loudSpeaker()

    /** true 只表示听到人声。没有可用 AEC、麦克风或前台资格时安全退回点按。 */
    @SuppressLint("MissingPermission")
    suspend fun detect(probe: VoicePauseProbe): Boolean = withContext(Dispatchers.IO) {
        var mic: AudioRecord? = null
        var echo: AcousticEchoCanceler? = null
        try {
            if (!supported()) return@withContext false
            val min = AudioRecord.getMinBufferSize(SpeechRecorder.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (min <= 0) return@withContext false
            val buffer = ShortArray(SpeechRecorder.RATE / 50) // 20 ms
            val recorder = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, SpeechRecorder.RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, buffer.size * 4))
            mic = recorder
            if (recorder.state != AudioRecord.STATE_INITIALIZED) return@withContext false
            echo = AcousticEchoCanceler.create(recorder.audioSessionId) ?: return@withContext false
            echo.setEnabled(true)
            if (!echo.enabled || !currentCoroutineContext().isActive) return@withContext false
            recorder.startRecording()
            var frames = 0
            while (currentCoroutineContext().isActive && recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                val count = recorder.read(buffer, 0, buffer.size)
                if (count <= 0 || recorder.activeRecordingConfiguration?.isClientSilenced == true) break
                if (frames++ % 5 == 0 && loudSpeaker()) break
                var energy = 0.0
                for (i in 0 until count) energy += buffer[i].toDouble() * buffer[i]
                val level = (sqrt(energy / count) / 32768.0).toFloat()
                val confirmed = try {
                    probe.observe(level) { voicePeriod(buffer, count) }
                } finally {
                    buffer.fill(0)
                }
                if (confirmed) return@withContext true
            }
            false
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: RuntimeException) {
            false
        } finally {
            echo?.release()
            mic?.release()
        }
    }
}
