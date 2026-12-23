package app.deskpet.hands

import android.content.Context
import app.deskpet.core.Touch
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.Executor

/** Gemini's part is played by a list of moves, which find their things by name. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PilotTest : Errands.Report {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val phone = FakePhone("Rahul Verma", "Mom").apply { page = FakePhone.Page.LIST }
    private val now = Executor(Runnable::run)
    private val hands = Hands(context, phone, {}, {}, {})
    private val errands = Errands({ hands }, now, now, this, {})
    private val seen = mutableListOf<JSONObject>()
    private var question: String? = null
    private var failure: String? = null
    private var outcome: Outcome? = null
    private var pictures = 0

    override fun onQuestion(about: String?) { question = about }
    override fun onFailure(text: String) { failure = text }
    override fun onNotAllowed() {}
    override fun onSent() {}
    override fun onStep(step: Step?, progress: Progress?) { shown += progress }
    private val shown = mutableListOf<Progress?>()

    /** Each move is an act, a word of the line to touch, and a text. */
    private fun pilot(goal: String, vararg moves: Triple<String, String, String>): Step.Pursue {
        val left = moves.toMutableList()
        val mind = Mind { situation, picture ->
            seen += situation
            if (picture != null) pictures++
            val (act, thing, text) = left.removeFirstOrNull() ?: Triple("fail", "", "no more ideas")
            val line = situation.getString("screen").lines().firstOrNull { thing.isNotEmpty() && thing in it && it.startsWith("[") }
            Course(listOf(Move(act, line?.substringAfter('[')?.substringBefore(']')?.toInt() ?: 0, text)), "step ${seen.size}")
        }
        val understand = { command: String ->
            when (command) {
                "go home" -> listOf(Step.Use(Touch.Press(Touch.Key.HOME)))
                "take a photo" -> listOf(photo)
                else -> emptyList()
            }
        }
        return Step.Pursue(Pilot(context, goal, JSONObject(), mind, understand) { outcome = it })
    }

    @Test
    fun `tells how far it is, and keeps its plan`() {
        val courses = mutableListOf(1 to 3, 2 to 3, 1 to 3, 7 to 3, 3 to 3)
        val plans = mutableListOf<String>()
        val mind = Mind { situation, _ ->
            plans += situation.optString("plan")
            val (part, parts) = courses.removeFirst()
            Course(listOf(if (courses.isEmpty()) Move("done") else Move(if (courses.size % 2 == 0) "up" else "down")), "plan ${plans.size}", Progress.of(part, parts))
        }
        errands.start(listOf(Step.Pursue(Pilot(context, "do it", JSONObject(), mind, { emptyList() }) { outcome = it })))
        assertEquals(listOf("", "plan 1", "plan 2", "plan 3", "plan 4"), plans)
        assertEquals("never backwards", listOf(1, 2, 3), shown.mapNotNull { it?.part }.distinct())
        assertNull("over", shown.last())
    }

    private var photos = 0
    private val photo = Step.Wait("take a photo", "no photo") { onEnd -> photos++; onEnd(null) }

    /** What went wrong for the user: the screen changes all the time, and none of it shows the photo. */
    @Test
    fun `takes a photo only once, whatever Gemini says`() {
        val again = Array(6) { move("command", text = if (it % 2 == 0) "take a photo" else "go home") }
        errands.start(listOf(pilot("take a photo and show it to Mom", *again, move("done"))))
        assertEquals(1, photos)
        val steps = seen.last().getJSONArray("steps")
        assertTrue(steps.getString(0), steps.getString(0).startsWith("command take a photo: done"))
        assertTrue(steps.getString(2), steps.getString(2).contains("failed") && steps.getString(2).contains("still missing"))
        errands.start(listOf(pilot("take two photos", move("command", text = "take a photo"), move("command", text = "take a photo"), move("done"))))
        assertEquals("unless there should be more", 3, photos)
    }

    @Test
    fun `knows what was done before it took over`() {
        errands.start(listOf(photo, Step.Use(Touch.ReadLast))) { why, done ->
            pilot("take a photo and read it", move("command", text = "take a photo"), move("done")).also { it.pilot.resume(done.mapNotNull(Step::inWords), why) }
        }
        assertEquals(1, photos)
        assertTrue(seen[0].getJSONArray("steps").getString(0).startsWith("take a photo: done"))
        assertNotNull(outcome)
    }

    @Test
    fun `does not press the same thing for ever`() {
        phone.page = FakePhone.Page.SHOP
        errands.start(listOf(pilot("look at my things", *Array(6) { move(if (it % 2 == 0) "tap" else "wait", if (it % 2 == 0) "Cart" else "") }, move("tap", "Cart"), move("done"))))
        assertEquals(listOf("cart", "cart", "cart"), phone.pressed)
    }

    private fun move(act: String, thing: String = "", text: String = "") = Triple(act, thing, text)

    @Test
    fun `looks, acts and looks again until it is done`() {
        errands.start(listOf(pilot("read what Mom wrote", move("tap", "Mom"), move("done", text = "Mom asks if you are coming"))))
        assertEquals("Mom asks if you are coming", outcome!!.text)
        assertFalse(outcome!!.isQuestion)
        assertEquals("Mom", phone.person)
        assertTrue(seen[0].toString(), seen[0].getString("screen").contains("button \"Mom | see you soon\""))
        assertTrue(seen[1].getString("screen").contains("\"Are you coming?\""))
        assertEquals("""tap "Mom"""", seen[1].getJSONArray("steps").getString(0))
    }

    @Test
    fun `takes over where the fixed rules fail`() {
        var reason = ""
        errands.start(listOf(Step.Use(Touch.ReadLast), Step.Use(Touch.Press(Touch.Key.HOME)))) { why, _ ->
            reason = why
            pilot("read the last message", move("tap", "Rahul"), move("done", text = "Are you coming?"))
        }
        assertTrue(reason, reason.contains("chat"))
        assertNull(failure)
        assertEquals("Are you coming?", outcome!!.text)
        assertEquals("the rest is its job too", FakePhone.Page.CHAT, phone.page)
    }

    @Test
    fun `asks before it sends, and then goes on`() {
        val steps = pilot("tell Mom hello", move("tap", "Mom"), move("type", "Message", "hello"), move("tap", "Send"), move("type", "Message", "hello"), move("tap", "Send"), move("done"))
        errands.start(listOf(steps))
        assertEquals("Sending to Mom", question)
        assertEquals(emptyList<String>(), phone.sent)
        assertNull(outcome)
        errands.answer(true)
        assertEquals("only once", listOf("Mom: hello"), phone.sent)
        assertNull(question)
        assertNotNull(outcome)
    }

    @Test
    fun `keeps off what is private or costs money`() {
        for (page in listOf(FakePhone.Page.BANK, FakePhone.Page.PASSWORD)) {
            phone.page = page
            errands.start(listOf(pilot("tap next", move("see"), move("done"))))
            assertEquals("nothing of it was sent", 0, seen.size)
            assertNotNull(failure)
        }
        failure = null
        phone.page = FakePhone.Page.SHOP
        errands.start(listOf(pilot("buy it", move("tap", "Pay"))))
        errands.start(listOf(pilot("buy it", move("point", text = "50,4"))))
        errands.start(listOf(pilot("buy it", move("point", text = "50,90"))))
        assertNotNull(failure)
        assertEquals(emptyList<String>(), phone.pressed)
    }

    @Test
    fun `does nothing serious that was not asked for`() {
        assertTrue(Safety.isUnasked("Delete chat", "open the chat with Mom"))
        assertFalse(Safety.isUnasked("Delete chat", "is chat ko hata do"))
        assertFalse(Safety.isUnasked("Settings", "open the chat with Mom"))
        assertTrue(Safety.isUnasked("call Mom", "read the last message"))
        assertFalse(Safety.isUnasked("call Mom", "Mom ko phone lagao"))
        errands.start(listOf(pilot("read it", move("command", text = "call 12345"), move("command", text = "go home"), move("done"))))
        assertTrue(seen[1].getJSONArray("steps").getString(0).contains("did not ask"))
        assertEquals(listOf("HOME"), phone.pressed)
    }

    @Test
    fun `does several moves for one answer, but believes the end only if something happened`() {
        val answers = mutableListOf(
            listOf(Move("tap", 99), Move("done", text = "too early")),
            listOf(Move("tap", 2), Move("done", text = "Opened")),
        )
        var asked = 0
        val pilot = Pilot(context, "open it", JSONObject(), { _, _ -> asked++; Course(answers.removeFirst()) }, { emptyList() }) { outcome = it }
        errands.start(listOf(Step.Pursue(pilot)))
        assertEquals("Opened", outcome!!.text)
        assertEquals(2, asked)
        assertEquals(FakePhone.Page.CHAT, phone.page)
    }

    @Test
    fun `him is whoever the open chat is with`() {
        phone.page = FakePhone.Page.CHAT
        phone.person = "Mom"
        errands.start(listOf(Step.Use(Touch.OpenChat("him"))))
        assertNull(failure)
        assertEquals("Mom", phone.person)
    }

    @Test
    fun `learns from what fails, and gives up in time`() {
        errands.start(listOf(pilot("look at it", move("tap"), move("see"), move("done"))))
        assertTrue(seen[1].getJSONArray("steps").getString(0).contains("failed"))
        assertEquals(1, pictures)
        outcome = null
        seen.clear()
        errands.start(listOf(pilot("wait", *Array(60) { move("wait") })))
        assertNotNull(outcome)
        assertTrue("${seen.size}", seen.size < 5)
    }

    @Test
    fun `shows no codes and card numbers to others`() {
        assertEquals("Your OTP is [hidden].", Safety.hide("Your OTP is 482913."))
        assertEquals("card [hidden]", Safety.hide("card 4111 1111 1111 1111"))
        assertEquals("Meet at 1830, room 204", Safety.hide("Meet at 1830, room 204"))
    }
}
