package app.deskpet.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import app.deskpet.ui.MainActivity

/** Wakes the phone for the next reminder, even from deep sleep. */
class AlarmScheduler(private val context: Context) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val wake = ActionReceiver.intent(context, ActionReceiver.WAKE)
    private var current: Pair<Long?, Boolean>? = null

    /** Replaces the scheduled moment; null cancels it. */
    fun schedule(millis: Long?, isAlarm: Boolean) {
        val next = millis to isAlarm
        // Something already due is scheduled again, in case it was missed.
        if (next == current && (millis == null || millis > System.currentTimeMillis())) return
        current = next
        when {
            millis == null -> alarms.cancel(wake)
            !alarms.canScheduleExactAlarms() -> alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, wake)
            // Shown by the system as an upcoming alarm, and never delayed.
            isAlarm -> alarms.setAlarmClock(AlarmManager.AlarmClockInfo(millis, openApp()), wake)
            else -> alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, wake)
        }
    }

    private fun openApp() = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
    )
}
