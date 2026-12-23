package app.deskpet.device

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.provider.CalendarContract.Instances
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/** Something in the calendar. [at] is null if it lasts all day. */
data class Appointment(val title: String, val at: LocalTime?)

/** Reads the phone's calendar. It is only told to the user, never sent anywhere. */
class Agenda(private val context: Context) {
    val isAllowed get() = context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PERMISSION_GRANTED

    /** What there is on [day], and not over by [from]. Waits for the calendar, so it belongs on a background thread. */
    fun on(day: LocalDate, from: Instant = Instant.now()): List<Appointment> {
        if (!isAllowed) return emptyList()
        val zone = ZoneId.systemDefault()
        val (start, end) = day.atStartOfDay(zone).toInstant() to day.plusDays(1).atStartOfDay(zone).toInstant()
        val columns = arrayOf(Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.VISIBLE)
        val all = mutableListOf<Pair<Instant, Appointment>>()
        Instances.query(context.contentResolver, columns, start.toEpochMilli(), end.toEpochMilli() - 1)?.use {
            while (it.moveToNext()) {
                val (begin, over) = Instant.ofEpochMilli(it.getLong(1)) to Instant.ofEpochMilli(it.getLong(2))
                val isAllDay = it.getInt(3) != 0
                // Whole days are kept in UTC, so the neighbouring ones may slip in.
                val isThen = if (isAllDay) day in begin.atZone(ZoneOffset.UTC).toLocalDate()..over.minusMillis(1).atZone(ZoneOffset.UTC).toLocalDate() else over > from
                val title = it.getString(0)?.trim().orEmpty()
                if (isThen && it.getInt(4) != 0 && title.isNotEmpty()) all += begin to Appointment(title, if (isAllDay) null else begin.atZone(zone).toLocalTime())
            }
        }
        return all.sortedBy { it.first }.map { it.second }.distinct()
    }
}
