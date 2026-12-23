package app.deskpet.core

import android.content.Context
import app.deskpet.device.Forecast
import app.deskpet.hands.FakePhone
import app.deskpet.mind.Advisor
import app.deskpet.mind.Reply
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.Duration

/** From a spoken sentence to a sent message. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SendingTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val phone = FakePhone("Mom", "Rahul Verma").apply { page = FakePhone.Page.LIST }
    private var advice = JSONObject()
    private val advisor = Advisor("") { _, _ ->
        val message = JSONObject().put("message", JSONObject().put("content", advice.toString()))
        Reply(200, JSONObject().put("choices", JSONArray().put(message)).toString())
    }
    private val brain = Brain(context, Forecast { throw IOException() }, advisor, { phone }).apply { isVisible = true }

    private fun pass(millis: Long) = shadowOf(context.mainLooper).idleFor(Duration.ofMillis(millis))

    /** Until the message is written, and waits to be sent. */
    private fun write() {
        brain.obey("message Mom hello")
        for (i in 1..2000) {
            if (brain.isSending) break
            Thread.sleep(5)
            pass(0)
        }
        assertEquals("Please check it. Sending to Mom in 5…", brain.question)
    }

    /** Longer than the countdown, with time for the other thread. */
    private fun waitLong() = repeat(20) {
        pass(500)
        Thread.sleep(20)
        pass(0)
    }

    private fun assertNotSent() {
        assertFalse(brain.isSending)
        assertNull(brain.question)
        waitLong()
        assertEquals(emptyList<String>(), phone.sent)
    }

    @Test
    fun `sends by itself after a moment to check`() {
        write()
        pass(2000)
        assertEquals("Please check it. Sending to Mom in 3…", brain.question)
        assertEquals(emptyList<String>(), phone.sent)
        pass(3000)
        // The pet's hands take real time.
        for (i in 1..1000) if (phone.sent.isEmpty()) Thread.sleep(10)
        assertEquals(listOf("Mom: hello"), phone.sent)
        assertNull(brain.question)
    }

    @Test
    fun `no, stop, another wish and a tap all keep it from sending`() {
        for (word in listOf("no", "stop", "change hello to hi")) {
            write()
            brain.obey(word)
            assertNotSent()
            phone.draft = ""
        }
        write()
        brain.poke()
        assertNotSent()
        phone.draft = ""
        write()
        brain.isVisible = false
        assertNotSent()
    }

    @Test
    fun `waits while the user is still speaking`() {
        write()
        brain.listen("no wait")
        waitLong()
        assertTrue(brain.isSending)
        assertEquals(emptyList<String>(), phone.sent)
        brain.obey("no")
        assertNotSent()
    }

    @Test
    fun `Gemini may pass on a no, but not a yes`() {
        brain.settings.mindKey = "key"
        write()
        advice = JSONObject().put("do", JSONArray(listOf("yes"))).put("say", "")
        brain.obey("ruko zara main sochta hoon bhai")
        repeat(20) { Thread.sleep(5); pass(0) }
        assertEquals(emptyList<String>(), phone.sent)
        advice = JSONObject().put("do", JSONArray(listOf("cancel"))).put("say", "")
        brain.obey("arre bhai rehne do usko abhi")
        repeat(20) { Thread.sleep(5); pass(0) }
        assertNotSent()
    }
}
