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
class Listener(private val context: Context) {
    interface Callback {
        fun onWords(soFar: String)
        /** Versions of what was said, the likeliest first. */
        fun onSentence(texts: List<String>)
        /** No words were understood. [heardSound] tells whether there was a voice at all. */
        fun onNothing(heardSound: Boolean, code: Int)
        fun onFailure(@StringRes reason: Int)
    }

    private var recognizer: SpeechRecognizer? = null

    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    fun start(callback: Callback) {
        cancel()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            callback.onFailure(R.string.no_speech_service)
            return
        }
        // Nothing more than this: with further wishes, some phones hear nothing at all.
        val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, LANGUAGE)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(Events(callback))
            startListening(request)
        }
    }

    fun cancel() {
        recognizer?.destroy()
        recognizer = null
    }

    private inner class Events(private val callback: Callback) : RecognitionListener {
        /** Kept because some phones come up empty at the end, after they had already understood. */
        private var soFar = ""
        private var heardSound = false

        override fun onPartialResults(results: Bundle) {
            if (recognizer == null) return
            soFar = all(results).firstOrNull() ?: return
            callback.onWords(soFar)
        }

        override fun onResults(results: Bundle) = end { finish(all(results), code = 0) }

        private fun finish(texts: List<String>, code: Int) = when {
            texts.isNotEmpty() -> callback.onSentence(texts)
            soFar.isNotEmpty() -> callback.onSentence(listOf(soFar))
            else -> callback.onNothing(heardSound, code)
        }

        override fun onError(error: Int) = end {
            Log.i("Deskpet", "Speech recognition ended with $error")
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> finish(emptyList(), error)
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                    callback.onFailure(R.string.need_internet)
                else -> callback.onFailure(R.string.cannot_listen)
            }
        }

        /** Some phones report more than one end, or one after a cancel. */
        private fun end(report: () -> Unit) {
            if (recognizer == null) return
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
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private companion object {
        const val LANGUAGE = "en-IN"
    }
}
