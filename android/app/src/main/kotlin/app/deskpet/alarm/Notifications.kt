package app.deskpet.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import app.deskpet.R
import app.deskpet.core.Ring
import app.deskpet.core.Settings
import app.deskpet.ui.MainActivity

class Notifications(private val context: Context, private val settings: Settings) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    init {
        manager.createNotificationChannels(
            listOf(
                channel(PET, R.string.channel_pet, NotificationManager.IMPORTANCE_LOW),
                // The app makes its own sound, so the channel is silent.
                channel(REMINDERS, R.string.channel_reminders, NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(null, null)
                    enableVibration(false)
                },
            ),
        )
    }

    /** Android requires this one to keep the pet running. */
    fun pet(): Notification = builder(PET)
        .setContentTitle(context.getString(R.string.pet_is_out))
        .setOngoing(true)
        .addAction(action(R.string.hide, ActionReceiver.HIDE))
        .build()

    /** While the pet leads the way. */
    fun road(place: String): Notification = builder(PET)
        .setContentTitle(context.getString(R.string.road_on, place))
        .setOngoing(true)
        .addAction(action(R.string.stop, ActionReceiver.END_ROUTE))
        .build()

    /** Shows another animal's face; only while the pet is running. */
    fun refreshPet() = manager.notify(PET_ID, pet())

    fun showRing(ring: Ring) {
        val dismiss = ActionReceiver.intent(context, ActionReceiver.DISMISS)
        val notification = builder(REMINDERS)
            .setContentTitle(ring.text)
            .setStyle(Notification.BigTextStyle().bigText(ring.text))
            .setCategory(if (ring.isAlarm) Notification.CATEGORY_ALARM else Notification.CATEGORY_REMINDER)
            .setContentIntent(activity(RingActivity::class.java))
            .setDeleteIntent(dismiss)
            .addAction(action(R.string.stop, ActionReceiver.DISMISS))
            .addAction(action(R.string.snooze, ActionReceiver.SNOOZE))
        // Covers the lock screen, like a normal alarm clock.
        if (ring.isAlarm) notification.setFullScreenIntent(activity(RingActivity::class.java), true)
        manager.notify(RING_ID, notification.build())
    }

    fun cancelRing() = manager.cancel(RING_ID)

    /** A passing mention, for when the pet is not there to say it. */
    fun showNote(text: String) =
        manager.notify(text.hashCode(), builder(REMINDERS).setContentTitle(text).setAutoCancel(true).build())

    private fun channel(id: String, @StringRes name: Int, importance: Int) =
        NotificationChannel(id, context.getString(name), importance)

    private fun builder(channel: String) = Notification.Builder(context, channel)
        .setSmallIcon(settings.animal.icon)
        .setColor(context.getColor(R.color.accent))
        .setContentIntent(activity(MainActivity::class.java))

    private fun action(@StringRes label: Int, action: String) =
        Notification.Action.Builder(null, context.getString(label), ActionReceiver.intent(context, action)).build()

    private fun activity(target: Class<*>) = PendingIntent.getActivity(
        context, 0, Intent(context, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        const val PET_ID = 1
        private const val RING_ID = 2
        const val ROAD_ID = 3
        private const val PET = "pet"
        private const val REMINDERS = "reminders"
    }
}
