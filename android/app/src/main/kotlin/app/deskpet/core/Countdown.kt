package app.deskpet.core

import android.os.Handler
import android.os.Looper

/**
 * Gives the user a few seconds to stop something. It waits while [isHeld], as
 * whoever speaks may be about to say no, but not forever: then it gives up.
 */
class Countdown(
    private val isHeld: () -> Boolean,
    /** Every second, with the seconds left. */
    private val onTick: (Int) -> Unit,
    private val onZero: () -> Unit,
    private val onGiveUp: () -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private val ticker = Runnable { tick() }
    private var left = 0
    private var held = 0

    fun start() {
        left = SECONDS
        held = 0
        onTick(left)
        next()
    }

    /** Starts over, for somebody who has just said something. */
    fun extend() {
        left = SECONDS
        onTick(left)
    }

    fun stop() = handler.removeCallbacks(ticker)

    private fun next() {
        stop()
        handler.postDelayed(ticker, 1000)
    }

    private fun tick() {
        if (isHeld()) {
            if (++held >= MOST_HELD) return onGiveUp()
            return next()
        }
        if (--left <= 0) return onZero()
        onTick(left)
        next()
    }

    companion object {
        const val SECONDS = 5
        private const val MOST_HELD = 30
    }
}
