package app.deskpet.core

import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CountdownTest {
    private var isHeld = false
    private val events = mutableListOf<Any>()
    private val countdown = Countdown({ isHeld }, { events += it }, { events += "sent" }, { events += "gave up" })

    private fun pass(seconds: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))

    @Test
    fun `counts down once`() {
        countdown.start()
        pass(20)
        assertEquals(listOf(5, 4, 3, 2, 1, "sent"), events)
    }

    @Test
    fun `can be stopped`() {
        countdown.start()
        pass(4)
        countdown.stop()
        pass(20)
        assertEquals(listOf(5, 4, 3, 2, 1), events)
    }

    @Test
    fun `waits for whoever speaks, but never sends while they do`() {
        countdown.start()
        pass(3)
        isHeld = true
        countdown.extend()
        pass(10)
        assertEquals(listOf(5, 4, 3, 2, 5), events)
        isHeld = false
        pass(6)
        assertEquals("sent", events.last())
        events.clear()
        isHeld = true
        countdown.start()
        pass(60)
        assertEquals(listOf(5, "gave up"), events)
    }
}
