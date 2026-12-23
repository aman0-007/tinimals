package app.deskpet.hands

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import android.telephony.TelephonyManager
import android.view.accessibility.AccessibilityNodeInfo
import app.deskpet.camera.Album
import app.deskpet.core.Engine
import app.deskpet.core.Deed
import app.deskpet.core.Touch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.Executor

/** Spoken sentences, carried out on a pretend phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ErrandsTest : Errands.Report {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val phone = FakePhone("Rahul Sharma", "Rahul Verma", "Mom", "Family Group").apply { page = FakePhone.Page.LIST }
    private val fox = File(System.getProperty("deskpet.characters"), "fox")
    private val engine = Engine(File(fox, "character.toml").readText(), File(fox, "sheet.png").readBytes(), "")
    private var question: String? = null
    private var failure: String? = null
    private var isAllowed = true
    private var sentCount = 0
    private var heard = mutableListOf<String>()
    private var marks = emptyList<Mark>()
    private var hands: Hands? = null
    private val now = Executor(Runnable::run)
    private var onSleep: () -> Unit = {}
    private val errands = Errands(
        { pause -> hands.takeIf { isAllowed } ?: if (isAllowed) Hands(context, phone, pause, { marks = it }, { heard += it }).also { hands = it } else null },
        now, now, this, { onSleep() },
    )

    override fun onQuestion(about: String?) { question = about }
    override fun onFailure(text: String) { failure = text }
    override fun onNotAllowed() { failure = "not allowed" }
    override fun onSent() { sentCount++ }
    override fun onStep(step: Step?, progress: Progress?) { tasks += step?.let { names.of(it, progress) } }
    private val names = TaskNames(context)
    private val tasks = mutableListOf<String?>()

    private val apps = mapOf("Maps" to "com.maps", "WhatsApp" to "com.whatsapp")

    private fun say(text: String) {
        failure = null
        errands.start(engine.obey(listOf(text), apps.keys.toList()).map { deed ->
            if (deed is Deed.CloseApp) deed.index?.let { apps.entries.elementAt(it) }.let { Step.Close(it?.value, it?.key) }
            else Step.Use((deed as Deed.Use).touch)
        })
    }

    @Test
    fun `sends a message only after a yes`() {
        say("message Mom I'm on my way")
        assertEquals("Sending to Mom", question)
        assertEquals(emptyList<String>(), phone.sent)
        assertTrue(errands.answer(true))
        assertEquals(listOf("Mom: I'm on my way"), phone.sent)
        assertEquals(1, sentCount)
        assertNull(question)
        assertFalse("only once", errands.answer(true))
        assertEquals(1, phone.sent.size)
    }

    @Test
    fun `does not send after a no, or after anything else`() {
        say("message Mom hello")
        errands.answer(false)
        say("press enter")
        assertNotNull("enter would send too", question)
        say("scroll up a little")
        assertNull(question)
        assertFalse(errands.answer(true))
        say("tap send")
        assertNotNull("and so would a tap", question)
        errands.stop()
        assertFalse(errands.answer(true))
        assertEquals(emptyList<String>(), phone.sent)
    }

    @Test
    fun `does not send if something changed after the question`() {
        say("message Mom hello")
        phone.draft = "hello there"
        errands.answer(true)
        assertNotNull(failure)
        say("send")
        phone.person = "Rahul Verma"
        errands.answer(true)
        assertNotNull(failure)
        assertEquals(emptyList<String>(), phone.sent)
        assertEquals(0, sentCount)
    }

    @Test
    fun `goes on after the yes`() {
        say("open Mom's chat then type hello then send then go back")
        assertEquals(FakePhone.Page.CHAT, phone.page)
        errands.answer(true)
        assertEquals(listOf("Mom: hello"), phone.sent)
        assertEquals(FakePhone.Page.LIST, phone.page)
    }

    @Test
    fun `asks which of two people`() {
        say("message Rahul saying hello")
        assertEquals("Which one: Rahul Sharma, Rahul Verma?", failure)
        assertEquals("", phone.draft)
        say("open Rahul Verma's chat and read the last message")
        assertEquals("Rahul Verma", phone.person)
        assertEquals(listOf("Are you coming?"), heard)
        say("open family group chat")
        assertEquals("comes out of the other chat first", "Family Group", phone.person)
        say("open Amit's chat")
        assertEquals("I found no chat with Amit", failure)
    }

    @Test
    fun `types, and takes it back`() {
        say("open Mom's chat")
        say("type I'm coming")
        say("type in ten minutes")
        assertEquals("I'm coming in ten minutes", phone.draft)
        say("delete that")
        assertEquals("I'm coming", phone.draft)
        say("delete everything")
        assertEquals("", phone.draft)
        say("send")
        assertNotNull(failure)
    }

    @Test
    fun `corrects a misheard word`() {
        say("open Mom's chat")
        say("change message to hello")
        assertEquals("the hint is not text", "", phone.draft)
        say("type message texting")
        assertEquals("message texting", phone.draft)
        say("change texting to testing one two")
        assertEquals("message testing one two", phone.draft)
        say("change banana to apple")
        assertEquals("I can't find \"banana\" in the text", failure)
        assertEquals("message testing one two", phone.draft)
    }

    @Test
    fun `numbers what can be tapped`() {
        say("show numbers")
        assertEquals(listOf(1, 2, 3, 4, 5), marks.map { it.number })
        say("tap 4")
        assertEquals("Mom", phone.person)
        assertEquals(0, marks.size)
    }

    @Test
    fun `keeps its hands off money and passwords`() {
        phone.page = FakePhone.Page.BANK
        say("tap search")
        assertNotNull(failure)
        phone.page = FakePhone.Page.PASSWORD
        say("type hunter2")
        assertNotNull(failure)
        say("tap next")
        assertNotNull(failure)
        phone.page = FakePhone.Page.SHOP
        say("tap pay")
        assertNotNull(failure)
        assertEquals(emptyList<String>(), phone.pressed)
        say("tap cart")
        assertEquals(listOf("cart"), phone.pressed)
        say("show numbers")
        say("tap 1")
        assertNotNull("not by number either", failure)
        assertEquals(listOf("cart"), phone.pressed)
    }

    @Test
    fun `presses the phone's own buttons, even where it touches nothing`() {
        phone.page = FakePhone.Page.BANK
        say("go to the previous screen then take a screenshot then volume down")
        say("switch to the last app")
        assertEquals(listOf("BACK", "SCREENSHOT", "VOLUME_DOWN", "RECENTS", "RECENTS"), phone.pressed)
        for (key in Touch.Key.entries) phone.press(key)
        assertNull(failure)
    }

    @Test
    fun `closes an app, by its button or with a swipe`() {
        for (helpful in listOf(true, false)) {
            phone.recent.run { clear(); addAll(listOf("WhatsApp Business", "WhatsApp", "YouTube")) }
            phone.isHelpful = helpful
            phone.page = FakePhone.Page.CHAT
            say("close WhatsApp")
            assertNull(failure)
            assertEquals(listOf("WhatsApp Business", "YouTube"), phone.recent)
            assertEquals(FakePhone.Page.HOME, phone.page)
        }
        phone.page = FakePhone.Page.SHOP
        say("close WhatsApp")
        assertEquals("WhatsApp isn't open", failure)
        assertEquals("the user stays where they were", FakePhone.Page.SHOP, phone.page)
    }

    @Test
    fun `says so if an app does not close`() {
        phone.isHelpful = false
        phone.isStubborn = true
        say("close WhatsApp")
        assertEquals("I left WhatsApp, but couldn't remove it from the recent apps", failure)
        assertEquals(FakePhone.Page.HOME, phone.page)
        say("close this app")
        assertEquals("No app is open here", failure)
    }

    @Test
    fun `closes all apps`() {
        say("close all apps")
        assertEquals(emptyList<String>(), phone.recent)
        assertNull(failure)
    }

    @Test
    fun `scrolls like a finger`() {
        say("scroll the screen little up")
        say("scroll down")
        assertEquals(listOf("swipe 480", "swipe -1200"), phone.pressed)
    }

    @Test
    fun `stops halfway when told to`() {
        var naps = 0
        onSleep = { if (++naps == 2) errands.stop() }
        say("scroll down then go home then go back")
        assertTrue("${phone.pressed}", phone.pressed.size < 3)
        assertNull(failure)
    }

    @Test
    fun `explains that it is not allowed`() {
        isAllowed = false
        say("go back")
        assertEquals("not allowed", failure)
    }

    @Test
    @Suppress("DEPRECATION")
    fun `reads what Android reports`() {
        fun node(top: Int, setUp: AccessibilityNodeInfo.() -> Unit) = AccessibilityNodeInfo.obtain().apply {
            isVisibleToUser = true
            packageName = "com.whatsapp"
            setBoundsInScreen(Rect(0, top, 100, top + 50))
            setUp()
        }
        val root = node(0) {}
        val row = node(100) { isClickable = true }
        shadowOf(row).addChild(node(100) { text = "Mom" })
        shadowOf(root).addChild(row)
        shadowOf(root).addChild(node(200) { isVisibleToUser = false; text = "hidden" })
        shadowOf(root).addChild(node(300) { isEditable = true; isShowingHintText = true; text = "Message"; viewIdResourceName = "com.whatsapp:id/entry" })
        val screen = screenOf(root)
        assertEquals(listOf("", "", "Mom", "Message"), screen.elements.map { it.label })
        assertEquals(100, screen.target(screen.elements[2]).area.top)
        assertTrue(screen.target(screen.elements[2]).isClickable)
        assertEquals("entry" to "", screen.field!!.id to screen.field!!.typed)
    }

    @Test
    fun `calling the pet in the middle of a task does not spoil it`() {
        // Its page covers WhatsApp for much longer than the pet looks for things.
        var naps = 0
        onSleep = {
            naps++
            phone.isCovered = naps in 2..60
        }
        say("message Mom hello")
        assertNull(failure)
        assertEquals("Sending to Mom", question)
        assertTrue(naps > 60)
        assertEquals("Step 1 of 3\nOpening the chat with Mom", tasks.first())
        assertNull("nothing is left to do", tasks.last())
    }

    @Test
    fun `what is asked during a task waits for its turn`() {
        val waiting = ArrayDeque<Runnable>()
        val done = mutableListOf<String>()
        val errands = Errands(
            { pause -> Hands(context, phone, pause, {}, {}) }, { waiting += it }, now, this, {},
        )
        errands.start(listOf(Step.Use(Touch.Press(Touch.Key.BACK))))
        errands.start(listOf(Step.Do(opens = "com.whatsapp") { done += "opened" }, Step.Use(Touch.Numbers)))
        errands.start(listOf(Step.Do { done += "light" }))
        assertEquals("only what is in nobody's way", listOf("light"), done)
        assertEquals(listOf("On it"), tasks)
        while (waiting.isNotEmpty()) waiting.removeFirst().run()
        assertEquals(listOf("light", "opened"), done)
        assertTrue("On it" in tasks && tasks.count { it == null } == 1 && tasks.last() == null)
    }

    @Test
    fun `uses its fingers in other ways`() {
        phone.page = FakePhone.Page.CHAT
        phone.person = "Mom"
        say("long press ok")
        say("zoom in")
        say("double tap are you coming")
        assertEquals(listOf("hold 540 545", "zoom in", "double tap 540 745"), phone.pressed.takeLast(3))
        say("brightness up")
        assertEquals(context.getString(app.deskpet.R.string.cannot_brighten), failure)
        phone.mayBrighten = true
        say("increase the brightness")
        assertEquals("brighter true", phone.pressed.last())
        say("read the screen")
        assertTrue(heard.last(), heard.last().contains("Are you coming?"))
        assertFalse("no buttons: ${heard.last()}", heard.last().contains("Send"))
        for (question in listOf("which is current app", "what app is this")) {
            say(question)
            assertEquals("This is ${phone.screen()!!.app}", heard.last())
        }
        say("select all")
        assertNull(failure)
    }

    @Test
    fun `holding a pay or send button is no way around the rules`() {
        phone.page = FakePhone.Page.SHOP
        say("long press pay")
        assertNotNull(failure)
        say("double tap pay")
        assertNotNull(failure)
        assertFalse("pay" in phone.pressed || phone.pressed.any { it.startsWith("hold") || it.startsWith("double") })
        phone.page = FakePhone.Page.CHAT
        phone.draft = "hello"
        say("double tap send")
        assertNotNull(question)
        assertTrue(phone.sent.isEmpty())
    }

    @Test
    fun `waits for a page that is still opening`() {
        phone.page = FakePhone.Page.HOME
        var naps = 0
        onSleep = { if (++naps == 5) { phone.page = FakePhone.Page.CHAT; phone.person = "Mom" } }
        say("tap are you coming")
        assertNull(failure)
        phone.page = FakePhone.Page.HOME
        naps = 0
        say("type hello")
        assertNull(failure)
        assertEquals("hello", phone.draft)
    }

    @Test
    fun `finds people who are spelled differently`() {
        say("open Raahul Vermaa's chat")
        assertNull(failure)
        assertEquals("Rahul Verma", phone.person)
    }

    @Test
    fun `searches in an app, and repeats what was asked`() {
        errands.start(listOf(Step.Find("Mom")))
        assertNull(failure)
        assertEquals(FakePhone.Page.SEARCH, phone.page)
        phone.page = FakePhone.Page.BANK
        errands.start(listOf(Step.Find("Mom")))
        assertNotNull("not in a bank", failure)
        phone.pressed.clear()
        say("scroll down three times")
        assertEquals(emptyList<String>(), phone.pressed)
        phone.page = FakePhone.Page.LIST
        say("scroll down three times and go back twice")
        assertEquals(listOf("swipe -1200", "swipe -1200", "swipe -1200", "BACK", "BACK"), phone.pressed)
    }

    /** WhatsApp gets the photo by Android's way of sharing, and shows [then]. */
    private fun shareTo(then: FakePhone.Page): MutableList<Intent> {
        val shared = mutableListOf<Intent>()
        val whatsApp = object : ContextWrapper(context) {
            override fun startActivity(intent: Intent) {
                shared += intent
                phone.page = then
            }
        }
        val album = Album(context).apply { keep(Uri.parse("content://media/photo/7")) }
        hands = Hands(whatsApp, phone, {}, {}, {}, album)
        return shared
    }

    @Test
    fun `sends the last photo to a person, after a moment to check`() {
        val shared = shareTo(FakePhone.Page.PEOPLE)
        say("send the photo to Mom")
        assertNull(failure)
        assertEquals("Sending to Mom", question)
        assertEquals(emptyList<String>(), phone.sent)
        assertEquals("content://media/photo/7", shared.single().getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java).toString())
        assertEquals("com.whatsapp", shared.single().`package`)
        errands.answer(true)
        assertEquals(listOf("Mom: photo"), phone.sent)
        assertEquals(1, sentCount)
    }

    @Test
    fun `sends a photo straight to a number`() {
        shadowOf(context.getSystemService(TelephonyManager::class.java)).setSimCountryIso("in")
        val shared = shareTo(FakePhone.Page.SHARE)
        say("send the photo to 98765 43210")
        assertEquals("Sending to 9876543210", question)
        assertEquals("919876543210@s.whatsapp.net", shared.single().getStringExtra("jid"))
        errands.answer(false)
        assertEquals(emptyList<String>(), phone.sent)
    }

    @Test
    fun `sends nothing if another chat is open by then`() {
        shareTo(FakePhone.Page.SHARE)
        say("send the photo to Mom")
        phone.person = "Rahul Verma"
        phone.draft = "half a message"
        phone.page = FakePhone.Page.CHAT
        errands.answer(true)
        assertNotNull(failure)
        assertEquals(emptyList<String>(), phone.sent)
    }

    @Test
    fun `the next step waits for the photo, and is left out without one`() {
        var end: ((String?) -> Unit)? = null
        val order = mutableListOf<String>()
        val photo = Step.Wait("take a photo", "no photo") { onEnd -> order += "camera"; end = onEnd }
        val next = Step.Do(opens = "com.whatsapp") { order += "WhatsApp" }
        var waited = 0
        onSleep = { if (++waited == 5) { order += "saved"; end!!(null) } }
        errands.start(listOf(photo, next))
        assertEquals(listOf("camera", "saved", "WhatsApp"), order)
        assertEquals(listOf("Step 1 of 2\nTaking a photo", "Step 2 of 2\nOn it", null), tasks.distinct())
        order.clear()
        onSleep = { end!!("the camera is busy") }
        errands.start(listOf(photo, next))
        assertEquals(listOf("camera"), order)
        assertEquals("the camera is busy", failure)
        order.clear()
        onSleep = {}
        errands.start(listOf(photo, next))
        assertEquals("no photo", failure)
        // The camera needs no permission to touch other apps.
        isAllowed = false
        failure = null
        onSleep = { end!!(null) }
        tasks.clear()
        errands.start(listOf(photo))
        assertNull(failure)
        assertTrue("the countdown says enough", tasks.all { it == null })
    }
}
