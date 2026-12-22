package app.deskpet.voice

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.StringRes
import app.deskpet.R

/** Listens to one sentence after the other until it is stopped, or nobody speaks for a while. */
class Session(private val listener: Listener, private val silencer: Silencer, private val events: Events) : Listener.Callback {
    interface Events {
        fun onWords(soFar: String)
        fun onSentence(texts: List<String>)
        /** It ended by itself. */
        fun onEnd(@StringRes reason: Int)
    }

    private val handler = Handler(Looper.getMainLooper())
    private var heardAt = 0L
    private var failures = 0
    private var isHushed = false

    var isOn = false
        private set

    fun start() {
        isOn = true
        isHushed = false
        failures = 0
        heardAt = now()
        silencer.start()
        next()
    }

    fun stop() {
        isOn = false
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
            silencer.start()
            next()
        }
    }

    override fun onWords(soFar: String) {
        heardAt = now()
        events.onWords(soFar)
    }

    override fun onSentence(texts: List<String>) {
        failures = 0
        heardAt = now()
        events.onSentence(texts)
        next()
    }

    /** Usual between two sentences. */
    override fun onNothing(heardSound: Boolean, code: Int) {
        failures = 0
        next()
    }

    override fun onFailure(reason: Int) = if (++failures >= MOST_FAILURES) end(reason) else next(RETRY_MILLIS * failures)

    @SuppressLint("MissingPermission") // Android reports a missing permission as a failure.
    private fun next(delay: Long = 0) {
        handler.removeCallbacksAndMessages(null)
        if (!isOn || isHushed) return
        if (now() - heardAt > QUIET_MILLIS) return end(R.string.session_quiet)
        handler.postDelayed({ if (isOn && !isHushed) listener.start(this) }, delay)
    }

    private fun end(@StringRes reason: Int) {
        stop()
        events.onEnd(reason)
    }

    private fun now() = SystemClock.elapsedRealtime()

    private companion object {
        const val QUIET_MILLIS = 60_000L
        const val RETRY_MILLIS = 500L
        const val MOST_FAILURES = 4
    }
}
