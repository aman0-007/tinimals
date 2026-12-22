package app.deskpet.voice

import android.Manifest
import android.content.res.AssetManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.RequiresPermission
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Waits for the pet's name with a small model on the phone itself. The sound
 * is thrown away at once. Use from the main thread; [onHeard] runs there too.
 */
class WakeListener(private val assets: AssetManager, private val onHeard: () -> Unit) {
    // The model belongs to this one thread.
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var spotter: KeywordSpotter? = null
    private var running: Future<*>? = null

    /** The spelling now listened for, or null. */
    @Volatile
    private var current: String? = null

    /** Listens for [keywords], as spelled by [WakeWords], until [stop] or the name is heard. */
    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    fun start(keywords: String) {
        if (keywords == current) return
        stop()
        current = keywords
        running = worker.submit {
            try {
                if (hears(keywords)) main.post(::report)
            } catch (e: RuntimeException) {
                // For example while a call holds the microphone. Tried again when the screen is next switched on.
                Log.w("Deskpet", "Cannot listen for the name", e)
            }
        }
    }

    /** Returns once the microphone is free for someone else. */
    fun stop() {
        current = null
        try {
            running?.get(STOP_MILLIS, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            Log.w("Deskpet", "The microphone is still busy")
        }
        running = null
    }

    private fun report() {
        if (current == null) return
        current = null
        onHeard()
    }

    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    private fun hears(keywords: String): Boolean {
        val spotter = spotter ?: load().also { spotter = it }
        val stream = spotter.createStream(keywords)
        try {
            Microphone().use { microphone ->
                while (current == keywords) {
                    stream.acceptWaveform(microphone.read(), Microphone.SAMPLE_RATE)
                    while (spotter.isReady(stream)) {
                        spotter.decode(stream)
                        if (spotter.getResult(stream).keyword.isNotEmpty()) return true
                    }
                }
            }
            return false
        } finally {
            stream.release()
        }
    }

    private fun load() = KeywordSpotter(
        assets,
        KeywordSpotterConfig(
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = "wake/encoder.onnx", decoder = "wake/decoder.onnx", joiner = "wake/joiner.onnx",
                ),
                tokens = "wake/tokens.txt",
                numThreads = 1,
            ),
            // The model insists on a list of its own; this one never matches.
            keywordsFile = "wake/none.txt",
            // Measured with many voices: hears nine in ten, and ignored all ordinary talk.
            keywordsScore = 1.5f,
            keywordsThreshold = 0.15f,
        ),
    )

    private companion object {
        const val STOP_MILLIS = 1500L
    }
}
