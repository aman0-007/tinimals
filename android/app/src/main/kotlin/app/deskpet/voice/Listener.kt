package app.deskpet.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.annotation.RequiresPermission
import androidx.annotation.StringRes
import app.deskpet.R

/**
 * Listens to one sentence at a time with the phone's own speech recognition,
 * which may send the sound to its maker. Everything runs on the main thread.
 */
class Listener(private val context: Context, private val language: () -> SpokenLanguage) {
    interface Callback {
        fun onWords(soFar: String)
        /** The voice stopped; the words are being worked out. */
        fun onVoiceEnd() {}
        /** Versions of what was said, the likeliest first. */
        fun onSentence(texts: List<String>)
        /** No words were understood. [heardSound] tells whether there was a voice at all. */
        fun onNothing(heardSound: Boolean, code: Int)
        fun onFailure(@StringRes reason: Int)
    }

    private var recognizer: SpeechRecognizer? = null
    /** Whom to tell; anything else comes from a sentence that is over. */
    private var events: Events? = null

    /** Quick to listen again after a sentence, because nothing has to be set up anew. */
    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    fun start(callback: Callback) {
        if (events != null) cancel()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            callback.onFailure(R.string.no_speech_service)
            return
        }
        // Nothing more than this: with further wishes, some phones hear nothing at all.
        val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language().tag)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        val events = Events(callback).also { events = it }
        val recognizer = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also { recognizer = it }
        recognizer.setRecognitionListener(events)
        recognizer.startListening(request)
    }

    fun cancel() {
        events = null
        recognizer?.destroy()
        recognizer = null
    }

    private inner class Events(private val callback: Callback) : RecognitionListener {
        /** Kept because some phones come up empty at the end, after they had already understood. */
        private var soFar = ""
        private var heardSound = false

        /** The user has finished, so that no word is missing. */
        private var isOver = false

        override fun onPartialResults(results: Bundle) {
            if (events !== this) return
            soFar = all(results).firstOrNull() ?: return
            callback.onWords(soFar)
        }

        override fun onResults(results: Bundle) {
            if (events !== this) return
            events = null
            finish(all(results), code = 0)
        }

        private fun finish(texts: List<String>, code: Int) = when {
            // What it showed on the way is one more version.
            texts.isNotEmpty() -> callback.onSentence((texts + soFar).filter { it.isNotEmpty() }.distinct())
            soFar.isNotEmpty() -> callback.onSentence(listOf(soFar))
            else -> callback.onNothing(heardSound, code)
        }

        override fun onError(error: Int) = end {
            Log.i("Deskpet", "Speech recognition ended with $error")
            // Whatever went wrong afterwards, these words were heard.
            if (soFar.isNotEmpty() && isOver) return@end finish(emptyList(), error)
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> finish(emptyList(), error)
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                    callback.onFailure(R.string.need_internet)
                ERROR_LANGUAGE_NOT_SUPPORTED, ERROR_LANGUAGE_UNAVAILABLE -> callback.onFailure(R.string.no_language)
                else -> callback.onFailure(R.string.cannot_listen)
            }
        }

        /** Some phones report more than one end, or one after a cancel. */
        private fun end(report: () -> Unit) {
            if (events !== this) return
            cancel()
            report()
        }

        private fun all(results: Bundle) =
            results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().filter { it.isNotBlank() }

        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {
            heardSound = true
        }

        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {
            isOver = true
            if (events === this) callback.onVoiceEnd()
        }
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private companion object {
        // The same numbers as in SpeechRecognizer.
        const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
        const val ERROR_LANGUAGE_UNAVAILABLE = 13
    }
}
