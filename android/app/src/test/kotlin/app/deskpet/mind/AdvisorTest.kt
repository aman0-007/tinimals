package app.deskpet.mind

import android.content.Context
import app.deskpet.core.Brain
import app.deskpet.device.Forecast
import app.deskpet.device.Place
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.Duration

/** Gemini's part, played by [answer]. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdvisorTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val sent = mutableListOf<JSONObject>()
    private var answer: (model: String) -> Reply = { suggest() }
    private var found: () -> Reply = { throw IOException() }
    private val advisor = Advisor("Be a pet.", "Know the world.", find = { _, _, body -> synchronized(sent) { sent += JSONObject(body) }.let { found() } }) { key, body ->
        assertEquals("secret", key)
        val request = JSONObject(body)
        synchronized(sent) { sent += request }
        answer(request.getString("model"))
    }

    private fun suggest(vararg commands: String, say: String = ""): Reply {
        val content = JSONObject().put("do", JSONArray(commands.toList())).put("say", say).toString()
        val choice = JSONObject().put("message", JSONObject().put("content", content))
        return Reply(200, JSONObject().put("choices", JSONArray().put(choice)).toString())
    }

    private fun ask(text: String, at: Long = 0) = advisor.ask("secret", listOf(text), "English", "Monday", at)

    @Test
    fun `tries another model when one is busy`() {
        answer = { if (it == "gemini-3.5-flash-lite") Reply(429, "") else suggest("go home") }
        assertEquals(listOf("go home"), ask("take me away").commands)
        assertEquals(2, sent.size)
        answer = { Reply(503, "") }
        assertEquals(Trouble.BUSY, assertThrows(NoAdvice::class.java) { ask("hi") }.trouble)
        answer = { throw IOException("offline") }
        assertEquals(Trouble.OFFLINE, assertThrows(NoAdvice::class.java) { ask("hi") }.trouble)
        answer = { Reply(200, "nonsense") }
        assertEquals(Trouble.BUSY, assertThrows(NoAdvice::class.java) { ask("hi") }.trouble)
        sent.clear()
        answer = { if (it == "gemini-3.5-flash-lite") Reply(400, "Not supported for this model") else suggest("go home") }
        assertEquals(listOf("go home"), ask("take me away").commands)
        sent.clear()
        answer = { Reply(400, "API key not valid.") }
        assertEquals(Trouble.KEY, assertThrows(NoAdvice::class.java) { ask("hi") }.trouble)
        assertEquals("no use in trying the others", 1, sent.size)
        assertThrows(NoAdvice::class.java) { advisor.ask("two words", listOf("hi"), "English", "Monday", 0) }
    }

    @Test
    fun `does not wait for a slow model`() {
        answer = { if (it == "gemini-3.5-flash-lite") Thread.sleep(6_000); suggest("go home") }
        val began = System.nanoTime()
        assertEquals(listOf("go home"), ask("take me away").commands)
        assertTrue((System.nanoTime() - began) / 1_000_000 < 4_000)
    }

    @Test
    fun `knows what is about the screen`() {
        for (text in listOf("summarise this chat", "reply to her that I am late", "what is the price of this phone", "isme kya likha hai"))
            assertTrue(text, AboutScreen.isLikely(text))
        for (text in listOf("who is the president of France", "remind me to send a message", "tell me a joke", "how is the weather this week"))
            assertFalse(text, AboutScreen.isLikely(text))
    }

    @Test
    fun `finds places`() {
        fun says(content: String) = Reply(200, JSONObject().put("choices", JSONArray().put(JSONObject().put("message", JSONObject().put("content", content)))).toString())
        answer = { says("""{"name":"Amazon rainforest","latitude":-3.4,"longitude":-62.2}""") }
        assertEquals(Place("Amazon rainforest", -3.4, -62.2), advisor.locate("secret", "amazon", "IN"))
        assertTrue(sent.last().toString().contains("Know the world."))
        answer = { says("""{"name":"","latitude":0,"longitude":0}""") }
        assertNull(advisor.locate("secret", "blah", "IN"))
        answer = { says("""{"name":"Moon","latitude":0.0,"longitude":0.0}""") }
        assertNull(advisor.locate("secret", "moon", "IN"))
    }

    @Test
    fun `remembers the last sentences for a while`() {
        fun messages() = sent.last().getJSONArray("messages").length()
        ask("send a message")
        ask("to Mom", at = 5_000)
        assertEquals("instructions, a question, an answer and a question", 4, messages())
        ask("hello", at = 500_000)
        assertEquals(2, messages())
    }

    private val brain by lazy {
        Brain(context, Forecast { throw IOException() }, advisor).apply { settings.mindKey = "secret" }
    }

    private fun saying(text: String): Reply {
        val choice = JSONObject().put("message", JSONObject().put("content", JSONObject().put("say", text).toString()))
        return Reply(200, JSONObject().put("choices", JSONArray().put(choice)).toString())
    }

    @Test
    fun `looks things up on the internet, or else opens a search`() {
        val parts = JSONArray().put(JSONObject().put("text", "hm").put("thought", true)).put(JSONObject().put("text", "**India** won by 6 runs [1, 2]."))
        found = { Reply(200, JSONObject().put("candidates", JSONArray().put(JSONObject().put("content", JSONObject().put("parts", parts)))).toString()) }
        say("look up who won the match")
        assertEquals("India won by 6 runs.", brain.speech?.text)
        assertTrue(sent.last().getJSONArray("tools").getJSONObject(0).has("google_search"))
        found = { Reply(429, "") }
        say("look up who won the cup")
        val search = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        assertEquals("who won the cup", search.data?.getQueryParameter("q"))
    }

    @Test
    fun `tells Gemini what it remembers only if allowed`() {
        brain.obey("remember that my wife is Priya")
        assertTrue(brain.question!!, brain.question!!.contains("Gemini"))
        answer = { suggest(say = "Nice!") }
        brain.answer(false)
        say("tell me something about my family")
        assertFalse(sent.last().toString().contains("Priya"))
        brain.settings.mindKnows = true
        say("tell me something about my family")
        assertTrue(sent.last().toString().contains("Priya"))
        say("tell me more about them")
        assertEquals("only once in a conversation", 1, sent.last().toString().split("wife is Priya").size - 1)
    }

    @Test
    fun `looks through the camera only if allowed`() {
        val app = shadowOf(RuntimeEnvironment.getApplication())
        brain.obey("look at this")
        shadowOf(context.mainLooper).idle()
        assertTrue(brain.question!!.contains("photo"))
        assertNull(app.nextStartedActivity)
        brain.answer(true)
        assertEquals("What is this?", app.nextStartedActivity.getStringExtra("question"))
        answer = { saying("A ripe mango!") }
        val picture = android.graphics.Bitmap.createBitmap(2000, 1000, android.graphics.Bitmap.Config.ARGB_8888)
        val jpeg = java.io.ByteArrayOutputStream().also { picture.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
        assertEquals("A ripe mango!", advisor.look("secret", "What is this?", jpeg, "English"))
        assertTrue(sent.last().toString().contains("data:image"))
    }

    /** Says [text] and waits for whatever Gemini thinks about it. */
    private fun say(text: String) {
        val before = sent.size
        brain.obey(text)
        repeat(50) {
            Thread.sleep(4)
            shadowOf(context.mainLooper).idleFor(Duration.ofMillis(5))
        }
        asked = sent.size > before
    }
    private var asked = false
    private val bubble get() = brain.speech?.text.orEmpty()

    @Test
    fun `asks only about what the pet does not know`() {
        say("what time is it")
        assertFalse(asked)
        assertTrue(bubble, bubble.startsWith("It's"))
        answer = { suggest("start stopwatch") }
        say("I wonder how long I can hold my breath")
        assertTrue(asked)
        assertTrue(brain.status().stopwatch)
        answer = { suggest(say = "Canberra!") }
        say("what is the capital of Australia")
        assertEquals("Canberra!", bubble)
        val request = sent.last().toString()
        assertFalse("tells nothing about the phone", request.contains("com.") || request.contains("apps"))
        brain.settings.mindKey = ""
        say("what is the capital of Australia")
        assertFalse(asked)
    }

    @Test
    fun `an answer to its question goes back to it`() {
        answer = { suggest(say = "Shall I dance?") }
        say("I am a little sad today my friend")
        answer = { suggest("dance") }
        say("yes")
        assertTrue(asked)
        say("yes")
        assertFalse("nothing was asked this time", asked)
    }

    @Test
    fun `never says yes for the user, and stop means stop`() {
        answer = { suggest("yes", "blah blah blah") }
        say("whatever you think is best for him")
        assertNull(brain.question)
        answer = { Thread.sleep(40); suggest("start stopwatch") }
        brain.obey("I wonder how long I can hold my breath")
        say("stop")
        assertFalse(brain.status().stopwatch)
    }

    @Test
    fun `does what it can by itself when Gemini is away`() {
        answer = { throw IOException("offline") }
        say("show number plate")
        assertEquals("Did you mean \"show numbers\"?", brain.question)
        answer = { Reply(403, "") }
        say("it is so dark in here my dear")
        assertTrue(bubble, bubble.contains("key"))
    }

    @Test
    fun `keeps only a key that works`() {
        var trouble: Trouble? = Trouble.BUSY
        brain.settings.mindKey = ""
        fun save() {
            brain.setMindKey(" secret ") { trouble = it }
            repeat(20) { Thread.sleep(5); shadowOf(context.mainLooper).idle() }
        }
        answer = { Reply(401, "") }
        save()
        assertEquals(Trouble.KEY to "", trouble to brain.settings.mindKey)
        answer = { suggest(say = "Hi!") }
        save()
        assertEquals(null to "secret", trouble to brain.settings.mindKey)
    }
}
