package io.github.mangi.eta.agent.voice

internal class RecordingAudioOutput(private val record: () -> Unit) : SpeechAudioOutput {
    override fun write(bytes: ByteArray) = record()
    override fun finish() = Unit
    override fun drained() = true
    override fun close() = Unit
}
