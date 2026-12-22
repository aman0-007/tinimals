package app.deskpet.voice

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper

/** The sound of music and videos, which the microphone's chime belongs to as well. */
interface MediaSound {
    val isMuted: Boolean
    val isPlaying: Boolean
    fun mute(on: Boolean)
}

/**
 * Keeps the phone from chiming each time its speech recognition starts over.
 * Android has no switch for that, so the media sound is muted for as long as
 * nothing else is playing. A mute of the user's own is left alone.
 */
class Silencer(private val sound: MediaSound) {
    private val handler = Handler(Looper.getMainLooper())
    private val look = Runnable { look() }
    private var isOurs = false

    /** How often in a row something was playing, or nothing was. */
    private var playing = 0
    private var silent = 0

    /** The first chime may be heard: it tells that the microphone is open. */
    fun start() {
        playing = 0
        silent = LONG
        handler.removeCallbacks(look)
        handler.postDelayed(look, LOOK_MILLIS)
    }

    fun stop() {
        handler.removeCallbacks(look)
        release()
    }

    /** Gives the sound back until it has been silent for a while. */
    fun pause() {
        silent = 0
        release()
    }

    private fun look() {
        // A chime is over before it is seen this often, so it must be music or a video.
        if (sound.isPlaying) playing++ else playing = 0
        if (playing >= LONG) pause() else if (playing == 0) silent++
        if (silent >= LONG && !sound.isMuted) {
            sound.mute(true)
            isOurs = true
        }
        handler.postDelayed(look, LOOK_MILLIS)
    }

    private fun release() {
        if (isOurs) sound.mute(false)
        isOurs = false
    }

    private companion object {
        const val LOOK_MILLIS = 1_000L
        const val LONG = 3
    }
}

/** The real one. Remembers that it was muted, in case the app ends before it could undo that. */
class PhoneSound(context: Context) : MediaSound {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val notes = context.getSharedPreferences("sound", Context.MODE_PRIVATE)

    init {
        if (notes.getBoolean(MUTED, false)) mute(false)
    }

    override val isMuted get() = audio.isStreamMute(AudioManager.STREAM_MUSIC)
    override val isPlaying get() = audio.isMusicActive

    override fun mute(on: Boolean) {
        notes.edit().putBoolean(MUTED, on).commit()
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (on) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE, 0)
    }

    private companion object {
        const val MUTED = "muted"
    }
}
