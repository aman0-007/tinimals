package app.deskpet.inbox

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Process
import android.service.notification.StatusBarNotification
import app.deskpet.brain
import app.deskpet.core.NewsStyle
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** From a notification to what the pet says about it, and back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InboxTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val brain = context.brain
    private val service = Robolectric.setupService(InboxService::class.java)
    private val app = shadowOf(RuntimeEnvironment.getApplication())
    private val said get() = brain.speech?.text.orEmpty()

    @Before
    fun setUp() {
        val manager = context.getSystemService(NotificationManager::class.java)
        shadowOf(manager).setNotificationListenerAccessGranted(ComponentName(context, InboxService::class.java), true)
        brain.isVisible = true
        pass()
    }

    @After
    fun tearDown() {
        brain.isVisible = false
        brain.forgetNotices()
    }

    private fun pass(millis: Long = 0) {
        shadowOf(context.mainLooper).idleFor(Duration.ofMillis(millis))
        brain.step(millis / 1000f)
    }

    private fun intent(action: String) = PendingIntent.getBroadcast(context, action.hashCode(), Intent(action), PendingIntent.FLAG_MUTABLE)

    private fun builder(category: String) =
        Notification.Builder(context, "chat").setSmallIcon(Icon.createWithResource(context, android.R.drawable.star_on)).setCategory(category)

    private fun chat(from: String, vararg texts: String): Notification {
        val style = Notification.MessagingStyle(Person.Builder().setName("Me").build())
        texts.forEach { style.addMessage(it, 0, Person.Builder().setName(from).build()) }
        val answer = Notification.Action.Builder(null, "Reply", intent("REPLY")).addRemoteInput(RemoteInput.Builder("words").build()).build()
        return builder(Notification.CATEGORY_MESSAGE).setContentTitle(from).setStyle(style).addAction(answer).build()
    }

    private fun post(notification: Notification, from: String = "com.whatsapp", id: Int = 1) =
        StatusBarNotification(from, from, id, null, 0, 0, 0, notification, Process.myUserHandle(), 0).also(service::onNotificationPosted)

    @Test
    fun `asks before it reads a message, and sends the answer after a moment to check`() {
        post(chat("Mom", "Where are you?"))
        post(chat("Mom", "Where are you?", "Call me"))
        assertNull("waits for the rest", brain.question)
        pass(3000)
        assertEquals("Mom wrote on whatsapp. Shall I read it?", brain.question)
        brain.obey("yes")
        pass()
        assertEquals("Mom on whatsapp: Where are you?. Call me", said)
        brain.obey("reply that I am on my way")
        pass()
        assertEquals("Please check it. Sending “I am on my way” to Mom in 5…", brain.question)
        assertTrue(app.broadcastIntents.none { it.action == "REPLY" })
        pass(6000)
        val sent = app.broadcastIntents.single { it.action == "REPLY" }
        assertEquals("I am on my way", RemoteInput.getResultsFromIntent(sent).getCharSequence("words"))
        assertNull(brain.question)
    }

    @Test
    fun `follows the way in Maps, and keeps it out of the messages`() {
        fun way(distance: String, category: String = Notification.CATEGORY_NAVIGATION) =
            builder(category).setOngoing(true).setContentTitle(distance).setContentText("Turn right onto Station Road").setSubText("9 min · 3 km").build()
        val maps = "com.google.android.apps.maps"
        val posted = post(way("300 m"), maps)
        pass()
        assertEquals("In 300 metres, turn right onto Station Road", said)
        pass(9000)
        assertEquals("→ 300 m\nTurn right onto Station Road\n9 min · 3 km", said)
        post(way("40 m", Notification.CATEGORY_SERVICE), maps)
        pass()
        assertEquals("Now turn right onto Station Road", said)
        assertNull(brain.question)
        service.onNotificationRemoved(posted)
        pass(9000)
        assertEquals("", said)
        val download = builder(Notification.CATEGORY_PROGRESS).setOngoing(true).setContentTitle("Downloading maps").build()
        post(download, maps)
        pass()
        assertEquals("", said)
    }

    @Test
    fun `a no keeps the answer from being sent`() {
        post(chat("Mom", "Where are you?"))
        pass(3000)
        brain.answer(false)
        brain.obey("reply that I am late")
        assertTrue(brain.isSending)
        brain.obey("stop")
        pass(8000)
        assertTrue(app.broadcastIntents.none { it.action == "REPLY" })
    }

    @Test
    fun `tells everything when asked, but no codes and nothing of banks`() {
        brain.settings.news = NewsStyle.OFF
        post(chat("Mom", "Lunch?"))
        post(builder(Notification.CATEGORY_EVENT).setContentTitle("Shop").setContentText("Your code is 482913").build(), "com.example.shop", 2)
        post(builder(Notification.CATEGORY_MESSAGE).setContentTitle("Bank").setContentText("You paid 500").build(), "com.mybank.app", 3)
        pass(3000)
        assertNull(brain.question)
        brain.obey("any new messages")
        pass()
        assertEquals("Mom on whatsapp: Lunch?\nShop on shop: Your code is [hidden]", said)
        brain.obey("any new messages")
        pass()
        assertEquals("Nothing new", said)
        post(chat("Mom", "Lunch?", "Hello?"))
        brain.obey("read my messages")
        pass()
        assertEquals("only what is new", "Mom on whatsapp: Hello?", said)
    }

    @Test
    fun `says who is calling and does what it is told`() {
        val call = Notification.CallStyle.forIncomingCall(Person.Builder().setName("Rahul").build(), intent("NO"), intent("YES"))
        brain.obey("pick up the phone")
        pass()
        assertEquals("Nobody is calling", said)
        val posted = post(builder(Notification.CATEGORY_CALL).setContentTitle("Rahul").setStyle(call).setFullScreenIntent(intent("SHOW"), true).build(), "com.example.dialer", 7)
        pass()
        assertEquals("Rahul is calling! Say “pick up” or “reject”", said)
        brain.obey("reject the call")
        assertNotNull(app.broadcastIntents.singleOrNull { it.action == "NO" })
        brain.obey("pick up the phone")
        assertNotNull(app.broadcastIntents.singleOrNull { it.action == "YES" })
        service.onNotificationRemoved(posted)
        brain.obey("reject the call")
        pass()
        assertEquals("Nobody is calling", said)
    }
}
