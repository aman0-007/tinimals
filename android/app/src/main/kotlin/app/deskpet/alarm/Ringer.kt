package app.deskpet.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.VibratorManager
import app.deskpet.R
import app.deskpet.core.Ring
import app.deskpet.core.Settings

/** Sound, vibration and the notification of a due reminder. */
class Ringer(private val context: Context, private val settings: Settings, private val notifications: Notifications) {
    private val vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator
    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null

    /** True until [stop], also after the sound has given up. */
    var isRinging = false
        private set

    /** Alarms repeat and ignore silent mode; other reminders chime once. */
    fun start(ring: Ring) {
        silence()
        isRinging = true
        notifications.showRing(ring)
        val attributes = AudioAttributes.Builder()
            .setUsage(if (ring.isAlarm) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        if (settings.sound) play(attributes, ring.isAlarm)
        vibrate(attributes, ring.isAlarm)
        if (ring.isAlarm) handler.postDelayed(::silence, GIVE_UP_MILLIS)
    }

    fun stop() {
        isRinging = false
        silence()
        notifications.cancelRing()
    }

    private fun play(attributes: AudioAttributes, loop: Boolean) {
        // Null if the phone's audio is unavailable; vibration still works then.
        player = MediaPlayer.create(context, R.raw.chime, attributes, 0)?.apply {
            isLooping = loop
            setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
            start()
        }
    }

    @Suppress("DEPRECATION") // The replacement needs Android 13.
    private fun vibrate(attributes: AudioAttributes, loop: Boolean) {
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 200, 150, 200, 1000), if (loop) 0 else -1)
        vibrator.vibrate(effect, attributes)
    }

    private fun silence() {
        handler.removeCallbacksAndMessages(null)
        player?.release()
        player = null
        vibrator.cancel()
    }

    private companion object {
        const val GIVE_UP_MILLIS = 3 * 60_000L
    }
}
