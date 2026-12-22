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
        /** Empty if nothing was said. */
        fun onSentence(text: String)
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
        override fun onPartialResults(results: Bundle) {
            if (recognizer != null) best(results).takeIf { it.isNotEmpty() }?.let(callback::onWords)
        }

        override fun onResults(results: Bundle) = end { callback.onSentence(best(results)) }

        override fun onError(error: Int) = end {
            Log.i("Deskpet", "Speech recognition ended with $error")
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> callback.onSentence("")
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

        private fun best(results: Bundle) =
            results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()

        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private companion object {
        const val LANGUAGE = "en-IN"
    }
}
