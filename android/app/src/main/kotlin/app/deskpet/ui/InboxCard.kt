package app.deskpet.ui

import android.Manifest.permission.ANSWER_PHONE_CALLS
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.provider.Settings
import app.deskpet.R
import app.deskpet.core.Settings as Choices
import app.deskpet.inbox.InboxService

/** Where to allow the pet to tell about messages and calls, and how it should. */
class InboxCard(private val activity: Activity, private val settings: Choices) {
    val view = activity.card(R.string.inbox) { addView(activity.text(activity.getString(R.string.inbox_help), 13f, R.color.muted)) }
    private val fixed = view.childCount

    /** Shows what is allowed now. */
    fun refresh() = with(activity) {
        view.removeViews(fixed, view.childCount - fixed)
        val isAllowed = InboxService.isAllowed(this)
        view.addView(row(getString(R.string.inbox_allow), state(isAllowed, ::openAccess)))
        if (!isAllowed) return@with view.addView(text(getString(R.string.hands_greyed), 13f, R.color.muted))
        val style = link(getString(settings.news.label)) {}
        style.setOnClickListener {
            settings.news = settings.news.next()
            style.setText(settings.news.label)
        }
        view.addView(row(getString(R.string.inbox_messages), style))
        view.addView(toggle(R.string.inbox_calls, settings.announceCalls) { settings.announceCalls = it })
        val mayAnswer = checkSelfPermission(ANSWER_PHONE_CALLS) == PERMISSION_GRANTED
        view.addView(row(getString(R.string.inbox_answer), state(mayAnswer) { if (!mayAnswer) requestPermissions(arrayOf(ANSWER_PHONE_CALLS), 0) }))
        view.addView(toggle(R.string.inbox_mind, settings.mindReads == true) { settings.mindReads = it })
        view.addView(text(getString(R.string.inbox_examples), 13f, R.color.muted))
    }

    private fun state(isOn: Boolean, onClick: () -> Unit) =
        activity.link(activity.getString(if (isOn) R.string.on else R.string.allow), onClick)

    private fun openAccess() = try {
        activity.startActivity(InboxService.settings(activity))
    } catch (_: ActivityNotFoundException) {
        activity.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }
}
