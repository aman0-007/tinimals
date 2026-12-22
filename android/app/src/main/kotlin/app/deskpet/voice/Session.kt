package app.deskpet.voice

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.StringRes
import app.deskpet.R

/**
 * Listens to one sentence, or to one after the other until it is stopped or
 * nobody speaks for a while. It listens on at once, whatever is being done
 * about the last sentence.
 */
class Session(
    private val listener: Listener,
    private val silencer: Silencer,
    private val events: Events,
    /** Puts a reason into words; the number tells how the phone's speech recognition gave up. */
    private val explain: (reason: Int, code: Int) -> String,
) : Listener.Callback {
    interface Events {
        fun onWords(soFar: String)
        /** The voice stopped; the words are being worked out. */
        fun onVoiceEnd()
        fun onSentence(texts: List<String>)
        /** Whether these words need not wait for more. */
        fun isClear(words: String): Boolean
        /** It ended by itself. */
        fun onEnd(reason: String)
    }

    private val handler = Handler(Looper.getMainLooper())
    private var heardAt = 0L
    private var failures = 0
    private var isHushed = false

    /** The words that will do if no others follow soon. */
    private var clear: String? = null
    private val hurry = Runnable {
        clear?.let {
            listener.cancel()
            onSentence(listOf(it))
        }
    }

    var isOn = false
        private set

    /** Whether it ends after one sentence. */
    var isSingle = false
        private set

    fun start(single: Boolean = false) {
        isOn = true
        isSingle = single
        isHushed = false
        failures = 0
        heardAt = now()
        // A single sentence keeps its chime, which tells when to speak.
        if (!single) silencer.start()
        next()
    }

    fun stop() {
        isOn = false
        clear = null
        handler.removeCallbacksAndMessages(null)
        listener.cancel()
        silencer.stop()
    }

    /** Closes the microphone while the pet speaks, so that it does not obey itself. */
    fun hush(on: Boolean) {
        if (!isOn || on == isHushed) return
        isHushed = on
        heardAt = now()
        if (on) {
            listener.cancel()
            silencer.stop()
        } else {
            if (!isSingle) silencer.start()
            next()
        }
    }

    override fun onWords(soFar: String) {
        heardAt = now()
        events.onWords(soFar)
        if (soFar == clear) return
        handler.removeCallbacks(hurry)
        clear = soFar.takeIf(events::isClear)
        if (clear != null) handler.postDelayed(hurry, HURRY_MILLIS)
    }

    override fun onVoiceEnd() = events.onVoiceEnd()

    override fun onSentence(texts: List<String>) {
        failures = 0
        heardAt = now()
        // First of all, so that nothing said in the meantime is missed.
        if (isSingle) stop() else listen()
        events.onSentence(texts)
    }

    /** Usual between two sentences. */
    override fun onNothing(heardSound: Boolean, code: Int) = when {
        !isSingle -> {
            failures = 0
            next()
        }
        // Once more, for whoever needed a moment to start.
        ++failures == 1 -> next()
        else -> end(if (heardSound) R.string.not_understood else R.string.no_sound, code)
    }

    override fun onFailure(reason: Int) =
        if (++failures >= MOST_FAILURES || isSingle) end(reason) else next(RETRY_MILLIS * failures)

    private fun next(delay: Long = 0) {
        handler.removeCallbacksAndMessages(null)
        if (!isOn || isHushed) return
        if (now() - heardAt > QUIET_MILLIS) return end(R.string.session_quiet)
        handler.postDelayed(::listen, delay)
    }

    @SuppressLint("MissingPermission") // Android reports a missing permission as a failure.
    private fun listen() {
        handler.removeCallbacksAndMessages(null)
        clear = null
        if (isOn && !isHushed) listener.start(this)
    }

    private fun end(@StringRes reason: Int, code: Int = 0) {
        stop()
        events.onEnd(explain(reason, code))
    }

    private fun now() = SystemClock.elapsedRealtime()

    private companion object {
        const val QUIET_MILLIS = 60_000L
        /** How long to wait for more words after a clear request. */
        const val HURRY_MILLIS = 600L
        const val RETRY_MILLIS = 500L
        const val MOST_FAILURES = 4
    }
}
