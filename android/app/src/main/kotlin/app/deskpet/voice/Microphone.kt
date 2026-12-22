package app.deskpet.voice

import android.Manifest
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.annotation.RequiresPermission

/** Sound for speech models, a short piece at a time. */
class Microphone @RequiresPermission(Manifest.permission.RECORD_AUDIO) constructor() : AutoCloseable {
    private val chunk = ShortArray(SAMPLE_RATE / 10)
    private val record = AudioRecord.Builder()
        .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
        .setAudioFormat(
            AudioFormat.Builder()
                .setSampleRate(SAMPLE_RATE)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .build(),
        )
        .setBufferSizeInBytes(SAMPLE_RATE * 2)
        .build()

    init {
        record.startRecording()
    }

    /** Waits for the next tenth of a second. */
    fun read(): FloatArray {
        val count = record.read(chunk, 0, chunk.size)
        check(count >= 0) { "the microphone failed with $count" }
        return FloatArray(count) { chunk[it] / 32768f }
    }

    override fun close() = record.release()

    companion object {
        const val SAMPLE_RATE = 16_000
    }
}
