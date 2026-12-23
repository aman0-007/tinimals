package app.deskpet.inbox

import android.Manifest.permission.ANSWER_PHONE_CALLS
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Bundle
import android.os.Parcelable
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import android.util.Log
import app.deskpet.brain
import app.deskpet.hands.Safety

/** Tells the pet about messages and calls, if the user allows it in Android's settings. Android runs it on the main thread. */
class InboxService : NotificationListenerService() {
    /** The notification of the call that is ringing. */
    private var ringing: String? = null

    private val ways by lazy { WayReader(this) }

    /** The notification that shows the way. */
    private var leading: String? = null

    override fun onListenerConnected() {
        activeNotifications.orEmpty().firstOrNull(ways::isWay)?.let(::follow)
        // What was there before is worth knowing, but no news.
        activeNotifications.orEmpty().forEach { notice(it)?.let(brain::keepNotice) }
    }

    override fun onListenerDisconnected() {
        ringing = null
        endWay()
        brain.forgetNotices()
    }

    override fun onNotificationPosted(posted: StatusBarNotification) {
        if (ways.isWay(posted)) return follow(posted)
        val caller = caller(posted.notification)
        if (caller != null) {
            if (ringing == posted.key) return
            ringing = posted.key
            return brain.onCall(caller)
        }
        // The call was taken: the same notification now shows how long it lasts.
        if (ringing == posted.key) endRinging()
        notice(posted)?.let { brain.onNotice(it, isQuiet(posted)) }
    }

    override fun onNotificationRemoved(removed: StatusBarNotification) {
        if (ringing == removed.key) endRinging()
        if (leading == removed.key) endWay()
        brain.dropNotice(removed.key)
    }

    private fun follow(posted: StatusBarNotification) {
        val way = ways.read(posted) ?: return
        leading = posted.key
        brain.onWay(way)
    }

    private fun endWay() {
        leading = null
        brain.onWay(null)
    }

    private fun endRinging() {
        ringing = null
        brain.onCall(null)
    }

    /** The user does not want to be disturbed by this now. */
    private fun isQuiet(posted: StatusBarNotification): Boolean {
        val ranking = Ranking()
        return currentRanking?.getRanking(posted.key, ranking) == true && (!ranking.matchesInterruptionFilter() || ranking.importance < NotificationManager.IMPORTANCE_DEFAULT)
    }

    /** Null for anything that is none of the pet's business, or no news to people. */
    private fun notice(posted: StatusBarNotification): Notice? {
        val notification = posted.notification
        val app = posted.packageName
        if (app == packageName || posted.isOngoing || notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        if (notification.category in NOISE) return null
        val name = nameOf(app)
        if (Safety.isPrivateApp(app, name)) return null
        val extras = notification.extras
        val messages = messagesIn(extras)
        val title = (extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) ?: extras.getCharSequence(Notification.EXTRA_TITLE))?.toString().orEmpty().trim()
        val texts = messages.ifEmpty { listOfNotNull((extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()) }
        val isMessage = messages.isNotEmpty() || notification.category == Notification.CATEGORY_MESSAGE
        return Notice(
            posted.key, app, name, title.ifEmpty { name }, texts.map(Safety::hide), isMessage,
            SystemClock.elapsedRealtime(), if (isMessage) answerTo(notification) else null,
        ).takeIf { texts.isNotEmpty() }
    }

    /** The last few, with the name of whoever wrote it in a group. */
    private fun messagesIn(extras: Bundle): List<String> {
        val all = Notification.MessagingStyle.Message.getMessagesFromBundleArray(parcelables(extras, Notification.EXTRA_MESSAGES))
        val isGroup = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)
        return all.takeLast(MOST_MESSAGES)
            // Without a sender, the user wrote it.
            .filter { it.senderPerson != null }
            .mapNotNull { message -> message.text?.toString()?.let { if (isGroup) "${message.senderPerson?.name}: $it" else it } }
    }

    @Suppress("DEPRECATION") // The new way needs Android 13.
    private fun parcelables(extras: Bundle, key: String): Array<Parcelable>? = extras.getParcelableArray(key)

    private fun answerTo(notification: Notification): ((String) -> Boolean)? {
        val action = notification.actions.orEmpty().firstOrNull { it.remoteInputs.orEmpty().any(RemoteInput::getAllowFreeFormInput) } ?: return null
        val inputs = action.remoteInputs
        return { words ->
            val filled = Intent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            RemoteInput.addResultsToIntent(inputs, filled, Bundle().apply { inputs.filter { it.allowFreeFormInput }.forEach { putCharSequence(it.resultKey, words) } })
            send(action.actionIntent, filled)
        }
    }

    /** Whoever is calling, or null if this is no ringing call. */
    private fun caller(notification: Notification): Caller? {
        if (notification.category != Notification.CATEGORY_CALL) return null
        val extras = notification.extras
        val (yes, no) = extras.intent(ANSWER) to extras.intent(DECLINE)
        val buttons = notification.actions.orEmpty()
        fun button(words: Regex) = buttons.firstOrNull { words.containsMatchIn(it.title ?: "") }?.actionIntent
        val answer = yes ?: button(ANSWERS) ?: return null
        val decline = no ?: button(DECLINES)
        val name = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        return Caller(name, { send(answer) || telephone { acceptRingingCall() } }, { decline != null && send(decline) || telephone { endCall() } })
    }

    @Suppress("DEPRECATION")
    private fun Bundle.intent(key: String): PendingIntent? = getParcelable(key)

    private fun send(what: PendingIntent, with: Intent? = null) = try {
        what.send(this, 0, with)
        true
    } catch (e: PendingIntent.CanceledException) {
        Log.i("Deskpet", "Too late for that", e)
        false
    }

    /** The phone itself, for calls whose notification does not help. */
    @SuppressLint("MissingPermission")
    private fun telephone(act: TelecomManager.() -> Unit): Boolean {
        if (checkSelfPermission(ANSWER_PHONE_CALLS) != PERMISSION_GRANTED) return false
        getSystemService(TelecomManager::class.java).act()
        return true
    }

    private fun nameOf(app: String) = try {
        packageManager.run { getApplicationLabel(getApplicationInfo(app, 0)).toString() }
    } catch (_: PackageManager.NameNotFoundException) {
        app.substringAfterLast('.')
    }

    companion object {
        private const val MOST_MESSAGES = 6

        // The same as in Notification.CallStyle.
        private const val ANSWER = "android.answerIntent"
        private const val DECLINE = "android.declineIntent"
        private val ANSWERS = Regex("answer|accept|receive|pick up|जवाब|उठा|स्वीकार", RegexOption.IGNORE_CASE)
        private val DECLINES = Regex("decline|reject|dismiss|hang up|अस्वीकार|काट", RegexOption.IGNORE_CASE)
        private val NOISE = setOf(
            Notification.CATEGORY_TRANSPORT, Notification.CATEGORY_SERVICE, Notification.CATEGORY_PROGRESS, Notification.CATEGORY_SYSTEM,
            Notification.CATEGORY_NAVIGATION, Notification.CATEGORY_CALL, Notification.CATEGORY_STATUS,
        )

        private fun name(context: Context) = ComponentName(context, InboxService::class.java)

        fun isAllowed(context: Context) = context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(name(context))

        /** Android's page for it. */
        fun settings(context: Context): Intent = Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, name(context).flattenToString())
    }
}
