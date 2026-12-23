package app.deskpet.ui

import android.Manifest.permission.READ_CALENDAR
import android.app.Activity
import android.content.pm.PackageManager.PERMISSION_GRANTED
import app.deskpet.R
import app.deskpet.core.Brain

/** What the pet remembers about the user, their own rules, and the calendar. */
class NotesCard(private val activity: Activity, private val brain: Brain) {
    private val notes = RemovableList(activity, brain::unnote)
    private val calendar = activity.column {}
    val view = activity.card(R.string.notes) {
        addView(activity.text(activity.getString(R.string.notes_help), 13f, R.color.muted))
        addView(notes)
        addView(activity.toggle(R.string.mind_knows, brain.settings.mindKnows == true) { brain.settings.mindKnows = it })
        addView(calendar)
        addView(activity.text(activity.getString(R.string.calendar_help), 13f, R.color.muted))
    }

    fun show(lines: List<String>) = notes.show(lines)

    /** Shows what is allowed now. */
    fun refresh() = with(activity) {
        val isAllowed = checkSelfPermission(READ_CALENDAR) == PERMISSION_GRANTED
        calendar.removeAllViews()
        calendar.addView(row(getString(R.string.calendar), link(getString(if (isAllowed) R.string.on else R.string.allow)) {
            if (!isAllowed) requestPermissions(arrayOf(READ_CALENDAR), 0)
        }))
    }
}
