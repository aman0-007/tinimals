package app.deskpet.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log

/** Says things aloud, unless the phone is on silent or vibrate. Use from the main thread. */
class PetVoice(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val rest = Runnable(::unload)
    private var sound: AudioTrack? = null

    private var speech: TextToSpeech? = null
    private var isLoaded = false

    /** What is being said, its number, and what waits for its end. */
    private var saying: String? = null
    private var turn = 0
    private val waiting = mutableListOf<() -> Unit>()

    /** Whether the voice heard last was only a stand-in for the wanted one. */
    var isMissing = false
        private set

    /** [onDone] runs once it was said, was cut short, or at once if it cannot be said. */
    fun speak(text: String, style: VoiceStyle, onDone: () -> Unit = {}) {
        val words = speakable(text)
        if (words == saying) {
            waiting += onDone
            return
        }
        stop()
        if (style == VoiceStyle.SILENT || words.isEmpty() || isPhoneSilent()) {
            onDone()
            return
        }
        saying = words
        waiting += onDone
        val mine = ++turn
        load {
            if (turn == mine && saying != null) say(it, words, style)
        }
    }

    /** Plays [samples], such as a roar. */
    fun play(samples: ShortArray) {
        stop()
        if (samples.isEmpty() || isPhoneSilent()) return
        val format = AudioFormat.Builder()
            .setSampleRate(SAMPLE_RATE)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        try {
            sound = AudioTrack.Builder()
                .setAudioAttributes(attributes(AudioAttributes.CONTENT_TYPE_SONIFICATION))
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

    /** Loads the voice, so that the first words come at once. */
    fun warmUp() {
        if (saying == null) load { main.postDelayed(rest, REST_MILLIS) }
    }

    fun stop() {
        sound?.release()
        sound = null
        if (saying == null) return
        speech?.stop()
        finish(turn)
    }

    private fun isPhoneSilent() = audio.ringerMode != AudioManager.RINGER_MODE_NORMAL

    private fun attributes(content: Int) = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
        .setContentType(content)
        .build()

    /** Google's speech, or the phone's own where that is not installed. */
    private fun load(use: (TextToSpeech) -> Unit) {
        main.removeCallbacks(rest)
        speech?.takeIf { isLoaded }?.let { return use(it) }
        speech?.shutdown()
        lateinit var loading: TextToSpeech
        loading = TextToSpeech(context, { status ->
            main.post {
                if (loading !== speech) return@post
                if (status == TextToSpeech.SUCCESS) {
                    isLoaded = true
                    loading.setAudioAttributes(attributes(AudioAttributes.CONTENT_TYPE_SPEECH))
                    loading.setOnUtteranceProgressListener(progress)
                    use(loading)
                } else {
                    Log.w("Deskpet", "No speech on this phone")
                    unload()
                    finish(turn)
                }
            }
        }, GOOGLE)
        speech = loading
    }

    /** It takes memory, so not for longer than needed. */
    private fun unload() {
        speech?.shutdown()
        speech = null
        isLoaded = false
    }

    private fun say(speech: TextToSpeech, words: String, style: VoiceStyle) {
        val installed = speech.voices.orEmpty().filter { TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features }.associateBy { it.name }
        val voice = style.voicesFor(words).firstNotNullOfOrNull(installed::get)
        isMissing = voice == null
        if (voice != null) speech.voice = voice else speech.language = style.languageFor(words)
        speech.setPitch(style.pitch)
        speech.setSpeechRate(style.rate)
        if (speech.speak(words, TextToSpeech.QUEUE_FLUSH, null, "$turn") != TextToSpeech.SUCCESS) finish(turn)
    }

    private val progress = object : UtteranceProgressListener() {
        override fun onStart(id: String) {}
        override fun onDone(id: String) = end(id)
        override fun onStop(id: String, interrupted: Boolean) = end(id)

        @Deprecated("Android still calls it")
        override fun onError(id: String) = end(id)

        private fun end(id: String) {
            main.post { finish(id.toInt()) }
        }
    }

    private fun finish(ended: Int) {
        if (ended != turn || saying == null) return
        saying = null
        main.postDelayed(rest, REST_MILLIS)
        val done = waiting.toList()
        waiting.clear()
        done.forEach { it() }
    }

    companion object {
        /** Google's speech, which has the natural voices. */
        const val GOOGLE = "com.google.android.tts"

        /** Of the signature sounds in characters/. */
        private const val SAMPLE_RATE = 22_050
        private const val REST_MILLIS = 180_000L

        /** Pictures such as 🎉 would be read out by their names. */
        private val PICTURES = Regex("[\\p{So}\\p{Sk}\\uFE0F\\u200D&&[^°]]+")

        fun speakable(text: String) = text.replace(PICTURES, " ").replace(Regex("\\s+"), " ").trim()
    }
}
