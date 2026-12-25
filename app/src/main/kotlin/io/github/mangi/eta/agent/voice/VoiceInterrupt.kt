package io.github.mangi.eta.agent.voice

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

/** 只比较回声消除后的电平，不缓存、转写或发送打断前的声音。 */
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

internal class VoiceInterrupt(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)

    private fun loudSpeaker(): Boolean {
        val personal = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
        }
        return !personal && audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 5 >=
            audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) * 4
    }

    fun supported(): Boolean =
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED &&
            AcousticEchoCanceler.isAvailable() && !loudSpeaker()

    /** true 只表示听到人声。没有可用 AEC、麦克风或前台资格时安全退回点按。 */
    @SuppressLint("MissingPermission")
    suspend fun detect(): Boolean = withContext(Dispatchers.IO) {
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
            val gate = VoiceInterruptGate()
            var frames = 0
            while (currentCoroutineContext().isActive && recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                val count = recorder.read(buffer, 0, buffer.size)
                if (count <= 0 || recorder.activeRecordingConfiguration?.isClientSilenced == true) break
                if (frames++ % 5 == 0 && loudSpeaker()) break
                var energy = 0.0
                for (i in 0 until count) energy += buffer[i].toDouble() * buffer[i]
                buffer.fill(0)
                if (gate.accept((sqrt(energy / count) / 32768.0).toFloat())) return@withContext true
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
