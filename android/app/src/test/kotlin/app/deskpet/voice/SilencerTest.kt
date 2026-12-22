package app.deskpet.voice

import android.os.Looper
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SilencerTest {
    private val sound = object : MediaSound {
        override var isMuted = false
        override var isPlaying = false
        override fun mute(on: Boolean) { isMuted = on }
    }
    private val silencer = Silencer(sound)

    private fun pass(seconds: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))

    @Test
    fun `mutes after the first chime and gives the sound back`() {
        silencer.start()
        assertFalse(sound.isMuted)
        pass(1)
        assertTrue(sound.isMuted)
        silencer.stop()
        assertFalse(sound.isMuted)
        pass(10)
        assertFalse("nothing goes on after the end", sound.isMuted)
    }

    @Test
    fun `lets a video be heard, but not a chime`() {
        silencer.start()
        pass(2)
        sound.isPlaying = true
        pass(2)
        sound.isPlaying = false
        pass(1)
        assertTrue(sound.isMuted)
        sound.isPlaying = true
        pass(3)
        assertFalse(sound.isMuted)
        pass(60)
        assertFalse(sound.isMuted)
        sound.isPlaying = false
        pass(3)
        assertTrue(sound.isMuted)
    }

    @Test
    fun `keeps a mute of the user's own`() {
        sound.isMuted = true
        silencer.start()
        pass(5)
        silencer.stop()
        assertTrue(sound.isMuted)
    }

    @Test
    fun `makes room for the pet's voice and the volume`() {
        silencer.start()
        pass(2)
        silencer.pause()
        assertFalse(sound.isMuted)
        // The user said "mute" meanwhile.
        sound.isMuted = true
        pass(10)
        silencer.stop()
        assertTrue(sound.isMuted)
    }
}
