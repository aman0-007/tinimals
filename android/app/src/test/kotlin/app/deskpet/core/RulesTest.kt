package app.deskpet.core

import android.Manifest
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CalendarContract
import app.deskpet.brain
import app.deskpet.device.Agenda
import app.deskpet.device.Appointment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/** What the pet does by itself, and what it tells about the day. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RulesTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val brain = context.brain
    private val said get() = brain.speech?.text.orEmpty()
    private val today = LocalDate.now()

    private fun pass(millis: Long = 100) {
        shadowOf(context.mainLooper).idleFor(Duration.ofMillis(millis))
        brain.step(millis / 1000f)
        shadowOf(context.mainLooper).idle()
    }

    /** A calendar with a meeting, one that is over, a holiday today and one tomorrow. */
    class FakeCalendar : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, columns: Array<out String>?, selection: String?, values: Array<out String>?, order: String?): Cursor {
            val (zone, today) = ZoneId.systemDefault() to LocalDate.now()
            fun at(hour: Int) = today.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
            fun day(plus: Long) = today.plusDays(plus).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            return MatrixCursor(columns).apply {
                addRow(arrayOf<Any>("Standup", at(15), at(16), 0, 1))
                addRow(arrayOf<Any>("Gym", at(6), at(7), 0, 1))
                addRow(arrayOf<Any>("Holiday", day(0), day(1), 1, 1))
                addRow(arrayOf<Any>("Tomorrow's holiday", day(1), day(2), 1, 1))
                addRow(arrayOf<Any>("Hidden", at(15), at(16), 0, 0))
            }
        }
        override fun getType(uri: Uri) = null
        override fun insert(uri: Uri, values: ContentValues?) = null
        override fun delete(uri: Uri, selection: String?, values: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
    }

    @Test
    fun `reads what is still to come from the calendar`() {
        val agenda = Agenda(context)
        val noon = today.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant()
        assertEquals("not allowed", emptyList<Appointment>(), agenda.on(today, noon))
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.READ_CALENDAR)
        Robolectric.setupContentProvider(FakeCalendar::class.java, CalendarContract.AUTHORITY)
        val found = agenda.on(today, noon)
        assertEquals(setOf(Appointment("Holiday", null), Appointment("Standup", LocalTime.of(15, 0))), found.toSet())
    }

    @Test
    fun `carries out the rules of the user, one after the other`() {
        brain.isVisible = true
        brain.obey("when I start charging do a dance")
        brain.obey("when I start charging then roll a dice")
        brain.obey("when I say party time then flip a coin")
        assertEquals(3, brain.status().notes.size)
        brain.obey("party time")
        pass()
        assertTrue("the coin flies", brain.picture.coin in 0..6)
        val heard = List(30) { pass(); said }.joinToString()
        assertTrue(heard, heard.contains("eads") || heard.contains("ails"))
        repeat(80) { pass() }
        brain.setBattery(50, false)
        brain.setBattery(50, true)
        pass()
        val toys = List(60) { pass(); brain.picture.coin }
        assertTrue("the die came second: $toys", toys.any { it >= 7 })
        brain.unnote(0)
        assertEquals(2, brain.status().notes.size)
        brain.isVisible = false
    }

    @Test
    fun `tells about the day`() {
        brain.isVisible = true
        brain.obey("tell me about my day")
        repeat(20) {
            Thread.sleep(5)
            shadowOf(context.mainLooper).idle()
        }
        assertTrue(said, said.startsWith("Good ") && said.contains("It's "))
        brain.obey("what's on my calendar today")
        assertEquals("Allow me to see your calendar in my app first", said)
        brain.isVisible = false
    }
}
