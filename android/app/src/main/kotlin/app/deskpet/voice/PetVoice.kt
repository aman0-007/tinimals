package app.deskpet.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.annotation.StringRes
import app.deskpet.R
import app.deskpet.core.Engine
import java.util.Locale

enum class VoiceStyle(@param:StringRes val label: Int) {
    CHIRPS(R.string.voice_chirps),
    WORDS(R.string.voice_words),
    SILENT(R.string.voice_silent);

    fun next() = entries[(ordinal + 1) % entries.size]
}

/** Says things aloud, unless the phone is on silent or vibrate. */
class PetVoice(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private val main = context.mainExecutor
    private var chirps: AudioTrack? = null
    private var words: TextToSpeech? = null

    /** [onDone] runs once words were said, or at once if they cannot be. */
    fun speak(text: String, style: VoiceStyle, height: Float, onDone: () -> Unit = {}) {
        stop()
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL || style != VoiceStyle.WORDS) onDone()
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        when (style) {
            VoiceStyle.CHIRPS -> chirp(Engine.babble(text, height))
            VoiceStyle.WORDS -> talk(text, onDone)
            VoiceStyle.SILENT -> {}
        }
    }

    /** Plays [samples], such as a roar. */
    fun play(samples: ShortArray) {
        stop()
        if (audio.ringerMode == AudioManager.RINGER_MODE_NORMAL) chirp(samples)
    }

    fun stop() {
        chirps?.release()
        chirps = null
        words?.stop()
    }

    private fun chirp(samples: ShortArray) {
        if (samples.isEmpty()) return
        val format = AudioFormat.Builder()
            .setSampleRate(BABBLE_RATE)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        try {
            chirps = AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(format)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(samples.size * 2)
                .build()
                .apply {
                    write(samples, 0, samples.size)
                    play()
                }
        } catch (e: UnsupportedOperationException) {
            Log.w("Deskpet", "No sound available", e)
        } catch (e: IllegalStateException) {
            Log.w("Deskpet", "No sound available", e)
        }
    }

    /** The phone's own speech, raised to the voice of a tiny robot. */
    private fun talk(text: String, onDone: () -> Unit) {
        val ready = words
        if (ready != null) {
            say(ready, text, onDone)
            return
        }
        words = TextToSpeech(context) { status ->
            val speech = words
            if (status != TextToSpeech.SUCCESS || speech == null) {
                onDone()
                return@TextToSpeech
            }
            speech.setLanguage(Locale.forLanguageTag("en-IN"))
            speech.setAudioAttributes(attributes)
            speech.setPitch(1.9f)
            speech.setSpeechRate(1.15f)
            say(speech, text, onDone)
        }
    }

    private fun say(speech: TextToSpeech, text: String, onDone: () -> Unit) {
        speech.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) {}
            override fun onDone(id: String) = end()
            override fun onStop(id: String, interrupted: Boolean) = end()

            @Deprecated("Android still calls it")
            override fun onError(id: String) = end()

            private fun end() {
                main.execute(onDone)
            }
        })
        if (speech.speak(text, TextToSpeech.QUEUE_FLUSH, null, "pet") != TextToSpeech.SUCCESS) onDone()
    }

    private companion object {
        /** BABBLE_RATE in the Rust core. */
        const val BABBLE_RATE = 22_050
    }
}
