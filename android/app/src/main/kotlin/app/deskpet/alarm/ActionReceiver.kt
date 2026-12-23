package app.deskpet.alarm

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.deskpet.brain

/** Handles due reminders and the buttons on notifications. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val brain = context.brain
        when (intent.action) {
            WAKE -> brain.wake()
            DISMISS -> brain.dismiss()
            SNOOZE -> brain.snooze()
            END_ROUTE -> brain.guide.end()
            HIDE -> brain.settings.enabled = false
        }
    }

    companion object {
        const val WAKE = "app.deskpet.WAKE"
        const val DISMISS = "app.deskpet.DISMISS"
        const val SNOOZE = "app.deskpet.SNOOZE"
        const val END_ROUTE = "app.deskpet.END_ROUTE"
        const val HIDE = "app.deskpet.HIDE"

        fun intent(context: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
            context, 0, Intent(context, ActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
