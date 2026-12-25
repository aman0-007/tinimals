package app.deskpet.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.TimeZone

/** Runs the real Rust pet through the real bridge, on the computer. */
class EngineTest {
    private val fox = File(System.getProperty("deskpet.characters"), "fox")
    private val manifest = File(fox, "character.toml").readText()
    private val sheet = File(fox, "sheet.png").readBytes()
    private val zone = TimeZone.getDefault()
    private val picture = Picture()

    /** Tuesday 22 Dec 2026, 15:00 in India. */
    private var now = 1_797_931_800_000L
    private lateinit var engine: Engine

    private fun start(memory: String = "") = Engine(manifest, sheet, memory) { now }

    private fun pass(seconds: Int): News? {
        now += seconds * 1000L
        return engine.step(seconds.toFloat(), true, picture)
    }

    @Before
    fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"))
        engine = start()
        engine.setScreen(Area(0, 80, 1080, 2200), 5)
        engine.setOptions(paused = true, stay = false)
    }

    @After
    fun tearDown() {
        engine.close()
        TimeZone.setDefault(zone)
    }

    @Test
    fun `stands on the ground and can be dragged and dropped`() {
        engine.step(0f, true, picture)
        assertEquals(774f to 2130f, picture.left to picture.top)
        assertTrue(picture.waitMillis in 1..60_000)
        engine.grab(864f, 2200f)
        engine.drag(500f, 1000f)
        engine.step(0.03f, true, picture)
        assertEquals(410f to 930f, picture.left to picture.top)
        engine.release(0f, 0f)
        repeat(100) { engine.step(0.03f, true, picture) }
        assertEquals(410f to 2130f, picture.left to picture.top)
    }

    @Test
    fun `rings an alarm and keeps other reminders after a restart`() {
        assertEquals("tea in 1:00", engine.add("tea 1m").text)
        assertEquals("Call Mom 17:00 today", engine.add("Call Mom at 5pm").text)
        engine.add("naïve “quotes” 🦊 every hour")
        val status = engine.status()
        assertEquals(now + 60_000, status.dueMillis)
        assertTrue(status.dueIsAlarm)
        assertEquals(Ring("tea!", true, false), pass(60)?.ring)
        assertEquals("tea!", engine.status().ringing)
        engine.dismiss()
        assertNull(engine.status().ringing)

        val memory = engine.memory()
        engine.close()
        engine = start(memory)
        assertEquals(listOf("naïve “quotes” 🦊 every 1h", "Call Mom 17:00 today"), engine.status().entries)
    }

    @Test
    fun `shows a ticker and says things`() {
        engine.startTimer(5)
        val speech = pass(1)?.speech
        assertEquals(Speech("4:59", isTicker = true), speech)
        assertTrue(picture.waitMillis <= 1000)
        engine.setBattery(50, false)
        engine.setBattery(50, true)
        assertFalse(pass(1)!!.speech!!.isTicker)
        assertNotNull(engine.togglePomodoro())
        assertEquals("Focus", engine.status().pomodoro)
    }

    @Test
    fun `explains what it does not understand`() {
        assertNotNull(engine.add("hello").error)
        assertNotNull(engine.preview("every day water").error)
        assertThrows(IllegalArgumentException::class.java) { start("{broken") }
        assertThrows(IllegalStateException::class.java) { engine.setBattery(-1, false) }
    }
}
