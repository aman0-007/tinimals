package app.deskpet.device

import android.content.Context
import android.media.AudioManager
import android.view.KeyEvent
import app.deskpet.core.Music

/** The buttons of a headset, which every music app listens to. */
class MusicKeys(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    val isPlaying get() = audio.isMusicActive

    fun press(music: Music) {
        val key = when (music) {
            Music.PLAY -> KeyEvent.KEYCODE_MEDIA_PLAY
            Music.PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE
            Music.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
            Music.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        }
        for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) audio.dispatchMediaKeyEvent(KeyEvent(action, key))
    }
}
