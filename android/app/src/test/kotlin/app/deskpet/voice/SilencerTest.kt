package app.deskpet.voice

import android.content.Context
import android.media.AudioManager
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SilencerTest {
    private val sounds = object : PhoneSounds {
        override var isPlaying = false
        var isMuted = false
        var isSmallMuted = false
        override fun muteMedia(on: Boolean) { isMuted = on }
        override fun muteSmall(on: Boolean) { isSmallMuted = on }
    }
    private val silencer = Silencer(sounds)

    private fun pass(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))

    @Test
    fun `is silent from the first chime to the last`() {
        silencer.start()
        assertTrue("before the microphone opens", sounds.isMuted && sounds.isSmallMuted)
        silencer.stop()
        assertTrue("the last chime comes a little later", sounds.isMuted && sounds.isSmallMuted)
        pass(1000)
        assertFalse(sounds.isMuted || sounds.isSmallMuted)
        pass(10_000)
        assertFalse("nothing goes on after the end", sounds.isMuted)
    }

    @Test
    fun `stays silent if it starts again at once`() {
        silencer.start()
        silencer.stop()
        silencer.start()
        pass(5000)
        assertTrue(sounds.isMuted && sounds.isSmallMuted)
    }

    @Test
    fun `lets a video be heard, but not a chime`() {
        sounds.isPlaying = true
        silencer.start()
        assertFalse(sounds.isMuted)
        assertTrue(sounds.isSmallMuted)
        pass(60_000)
        assertFalse(sounds.isMuted)
        sounds.isPlaying = false
        pass(3000)
        assertTrue(sounds.isMuted)
        sounds.isPlaying = true
        pass(2000)
        assertTrue("this may be a chime", sounds.isMuted)
        pass(1000)
        assertFalse(sounds.isMuted)
    }

    @Test
    fun `the pet speaks when it can be heard`() {
        val said = mutableListOf<String>()
        silencer.whenHeard { said += "one" }
        silencer.start()
        silencer.stop()
        silencer.whenHeard { said += "two" }
        assertEquals(listOf("one"), said)
        pass(1000)
        assertEquals(listOf("one", "two"), said)
    }

    @Test
    fun `makes room for the volume and for music`() {
        silencer.start()
        silencer.pause()
        assertFalse(sounds.isMuted)
        pass(2000)
        assertFalse(sounds.isMuted)
        pass(1000)
        assertTrue(sounds.isMuted)
    }

    @Test
    fun `leaves the user's own mute and the ringing alone, and tidies up after a crash`() {
        val context: Context = RuntimeEnvironment.getApplication()
        val audio = context.getSystemService(AudioManager::class.java)
        fun isMuted(stream: Int) = audio.isStreamMute(stream)
        AndroidSounds(context).run { muteMedia(true); muteSmall(true) }
        assertTrue(isMuted(AudioManager.STREAM_MUSIC) && isMuted(AudioManager.STREAM_NOTIFICATION) && isMuted(AudioManager.STREAM_SYSTEM))
        assertFalse(isMuted(AudioManager.STREAM_RING) || isMuted(AudioManager.STREAM_ALARM))
        val sounds = AndroidSounds(context)
        assertFalse(isMuted(AudioManager.STREAM_MUSIC) || isMuted(AudioManager.STREAM_NOTIFICATION) || isMuted(AudioManager.STREAM_SYSTEM))
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
        sounds.muteMedia(true)
        sounds.muteMedia(false)
        assertTrue(isMuted(AudioManager.STREAM_MUSIC))
    }
}
