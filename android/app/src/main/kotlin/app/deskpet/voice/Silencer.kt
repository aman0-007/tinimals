package app.deskpet.voice

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.util.Log

/** The sounds of the phone that the microphone's chime may belong to. */
interface PhoneSounds {
    /** Music, a video or a game. */
    val isPlaying: Boolean
    fun muteMedia(on: Boolean)
    /** Small sounds, such as those of notifications. Never the ringing of a call. */
    fun muteSmall(on: Boolean)
}

/**
 * Keeps the phone from chiming each time its speech recognition starts or
 * ends. Android has no switch for that, so sounds are muted from before the
 * microphone opens until just after it has closed. Music may go on.
 */
class Silencer(private val sounds: PhoneSounds) {
    private val handler = Handler(Looper.getMainLooper())
    private val look = Runnable { look() }
    private val release = Runnable { release() }
    private var isOn = false
    private var isMediaMuted = false
    private var waiting: (() -> Unit)? = null

    /** How often in a row something was playing, or nothing was. */
    private var playing = 0
    private var silent = 0

    /** To be called before the microphone opens. */
    fun start() {
        handler.removeCallbacksAndMessages(null)
        waiting = null
        isOn = true
        sounds.muteSmall(true)
        playing = 0
        // Whatever plays now is no chime yet.
        silent = if (!isMediaMuted && sounds.isPlaying) 0 else LONG
        if (silent == LONG) muteMedia(true)
        handler.postDelayed(look, LOOK_MILLIS)
    }

    /** Gives the sounds back once the last chime is over. */
    fun stop() {
        if (!isOn) return
        isOn = false
        handler.removeCallbacks(look)
        handler.postDelayed(release, CHIME_MILLIS)
    }

    /** Gives the media sound back until it has been silent for a while. */
    fun pause() {
        silent = 0
        muteMedia(false)
    }

    /** Does [act] as soon as it can be heard. Only the latest one waits. */
    fun whenHeard(act: () -> Unit) = if (!isOn && isMediaMuted) waiting = act else act()

    private fun look() {
        // A chime is over before it is seen this often, so it must be music or a video.
        if (sounds.isPlaying) playing++ else playing = 0
        if (playing >= LONG) pause() else if (playing == 0) silent++
        // Again each time, as the volume keys end a mute.
        if (silent >= LONG) muteMedia(true)
        handler.postDelayed(look, LOOK_MILLIS)
    }

    private fun release() {
        muteMedia(false)
        sounds.muteSmall(false)
        waiting?.invoke()
        waiting = null
    }

    private fun muteMedia(on: Boolean) {
        if (on || isMediaMuted) sounds.muteMedia(on)
        isMediaMuted = on
    }

    private companion object {
        const val LOOK_MILLIS = 1_000L
        const val LONG = 3
        const val CHIME_MILLIS = 700L
    }
}

/**
 * The real ones. Mutes only what the user has not muted already, and remembers
 * that, in case the app ends before it could undo it.
 */
class AndroidSounds(context: Context) : PhoneSounds {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val notes = context.getSharedPreferences("sound", Context.MODE_PRIVATE)

    init {
        // Written by earlier versions.
        if (notes.getBoolean("muted", false)) set(AudioManager.STREAM_MUSIC, false)
        notes.edit().remove("muted").apply()
        (SMALL + AudioManager.STREAM_MUSIC).forEach(::unmute)
    }

    override val isPlaying get() = audio.isMusicActive

    override fun muteMedia(on: Boolean) = if (on) mute(AudioManager.STREAM_MUSIC) else unmute(AudioManager.STREAM_MUSIC)

    override fun muteSmall(on: Boolean) {
        if (!on) return SMALL.forEach(::unmute)
        // Otherwise they are silent anyway, and better left alone.
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        for (stream in SMALL.filterNot { notes.getBoolean(linked(it), false) }) {
            mute(stream)
            // On some phones calls would be silent too, so never again there.
            if (audio.ringerMode == AudioManager.RINGER_MODE_NORMAL && !audio.isStreamMute(AudioManager.STREAM_RING)) continue
            unmute(stream)
            if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
            notes.edit().putBoolean(linked(stream), true).apply()
        }
    }

    private fun mute(stream: Int) {
        if (audio.isStreamMute(stream)) return
        notes.edit().putBoolean(muted(stream), true).commit()
        set(stream, true)
    }

    private fun unmute(stream: Int) {
        if (!notes.getBoolean(muted(stream), false)) return
        set(stream, false)
        notes.edit().remove(muted(stream)).commit()
    }

    private fun set(stream: Int, isMuted: Boolean) = try {
        audio.adjustStreamVolume(stream, if (isMuted) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE, 0)
    } catch (e: SecurityException) {
        Log.i("Deskpet", "Do not disturb guards sound $stream", e)
        Unit
    }

    private fun muted(stream: Int) = "muted $stream"
    private fun linked(stream: Int) = "rings $stream"

    private companion object {
        val SMALL = listOf(AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_SYSTEM)
    }
}
