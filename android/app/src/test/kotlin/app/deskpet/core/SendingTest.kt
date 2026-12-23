package app.deskpet.core

import android.Manifest
import android.content.Context
import app.deskpet.brain
import app.deskpet.camera.SnapActivity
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
import org.robolectric.Robolectric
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

    private fun moves(act: String, text: String) =
        JSONObject().put("moves", JSONArray(listOf(JSONObject().put("act", act).put("at", 0).put("text", text))))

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

    /** What fails by the rules goes on with Gemini, once the user lets it see the screen. */
    @Test
    fun `asks before Gemini may see the screen`() {
        fun wait(isOver: () -> Boolean) {
            for (i in 1..1000) if (!isOver()) { Thread.sleep(5); pass(0) }
            assertTrue(isOver())
        }
        brain.settings.mindKey = "key"
        advice = moves("done", "Mom asks where you are")
        val permission = context.getString(app.deskpet.R.string.mind_may_see)
        brain.obey("read the last message")
        wait { brain.question == permission }
        assertNull(brain.settings.mindSees)
        brain.obey("yes")
        wait { brain.speech?.text == "Mom asks where you are" }
        assertEquals(true, brain.settings.mindSees)
        brain.settings.mindSees = null
        brain.obey("read the last message")
        wait { brain.question == permission }
        brain.answer(false)
        assertEquals(false, brain.settings.mindSees)
        brain.obey("read the last message")
        wait { brain.speech?.text == context.getString(app.deskpet.R.string.not_in_chat) }
        assertNull("not asked again", brain.question)
    }

    /** A helper that Gemini itself calls for. */
    @Test
    fun `a task for the screen is carried out there`() {
        brain.settings.mindKey = "key"
        brain.settings.mindSees = true
        advice = moves("ask", "Which Mom?").put("do", JSONArray(listOf("on the screen: tell what Mom wrote"))).put("say", "")
        brain.obey("what does she want from me today")
        for (i in 1..1000) if (brain.speech?.text != "Which Mom?") { Thread.sleep(5); pass(0) }
        assertEquals("Which Mom?", brain.speech?.text)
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

    /** The whole sentence, understood without any help. */
    @Test
    fun `nothing is shared before the photo is taken, or without one`() {
        phone.page = FakePhone.Page.HOME
        brain.obey("take a picture and share it to 98765 43210")
        repeat(20) { Thread.sleep(5); pass(0) }
        val app = shadowOf(RuntimeEnvironment.getApplication())
        assertEquals(SnapActivity::class.java.name, app.nextStartedActivity.component?.className)
        assertNull("it waits for the photo", app.nextStartedActivity)
        brain.onNoPhoto("no camera today")
        for (i in 1..1000) if (brain.speech?.text != "no camera today") { Thread.sleep(5); pass(0) }
        assertEquals("no camera today", brain.speech?.text)
        assertNull(app.nextStartedActivity)
        assertNull(brain.question)
    }

    @Test
    fun `stop closes the camera at once, and only that`() {
        val app = shadowOf(RuntimeEnvironment.getApplication())
        app.grantPermissions(Manifest.permission.CAMERA)
        brain.obey("timer 10 minutes")
        for (word in listOf("stop", "cancel", "uh stop")) {
            brain.obey("take a picture and share it to 98765 43210")
            for (i in 1..1000) if (app.peekNextStartedActivity() == null) { Thread.sleep(5); pass(0) }
            val camera = Robolectric.buildActivity(SnapActivity::class.java, app.nextStartedActivity).create().start()
            brain.cancelPhoto = context.brain.cancelPhoto
            // Before the sentence is over.
            if (word == "uh stop") brain.listen(word) else brain.obey(word)
            assertTrue(word, camera.get().isFinishing)
            brain.listen(null)
            brain.onNoPhoto("no photo")
            repeat(20) { Thread.sleep(10); pass(0) }
            assertNull("nothing goes on", app.nextStartedActivity)
            assertEquals("no photo", brain.speech?.text)
            camera.stop().destroy()
            assertNull(context.brain.cancelPhoto)
            brain.cancelPhoto = null
        }
        // What was heard already does not count twice.
        brain.obey("stop")
        assertEquals(1, brain.status().entries.size)
        pass(4000)
        brain.obey("stop")
        assertEquals("OK! Timer cancelled", brain.speech?.text)
        assertEquals(0, brain.status().entries.size)
    }

    @Test
    fun `stop ends a message before a timer`() {
        brain.obey("timer 10 minutes")
        write()
        brain.obey("stop")
        assertNotSent()
        assertEquals(1, brain.status().entries.size)
    }
}
