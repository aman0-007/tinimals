package app.deskpet.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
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
        /** Versions of what was said, the likeliest first; empty if nothing was. */
        fun onSentence(texts: List<String>)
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
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, MOST_VERSIONS)
            // Leaves time to think in the middle of a sentence. Not every phone listens to this.
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, PAUSE_MILLIS)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, PAUSE_MILLIS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            request.putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(COMMANDS))
        }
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

        override fun onResults(results: Bundle) = end { callback.onSentence(all(results)) }

        override fun onError(error: Int) = end {
            Log.i("Deskpet", "Speech recognition ended with $error")
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> callback.onSentence(emptyList())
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

        private fun best(results: Bundle) = all(results).firstOrNull().orEmpty()

        private fun all(results: Bundle) =
            results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().filter { it.isNotBlank() }

        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private companion object {
        const val LANGUAGE = "en-IN"
        const val MOST_VERSIONS = 5
        const val PAUSE_MILLIS = 1_500

        /** Words to expect, so that they are not taken for others that sound alike. */
        val COMMANDS = listOf(
            "type", "send", "scroll up", "scroll down", "go back", "go home", "open WhatsApp", "open chat", "read the last message",
            "delete that", "press enter", "show numbers", "tap", "start listening", "stop listening",
        )
    }
}
