package app.deskpet.ui

import android.content.Context
import android.widget.LinearLayout
import app.deskpet.R
import app.deskpet.core.Brain

/** Edits the names the pet wakes up to. */
class NamesForm(context: Context, private val brain: Brain) : LinearLayout(context) {
    private val names = context.field(brain.settings.names, context.getString(R.string.names), ::save)
    private val note = context.text(context.getString(R.string.names_help), 13f, R.color.muted)

    init {
        orientation = VERTICAL
        addView(context.text(context.getString(R.string.names)))
        addView(context.fieldRow(names, ::save))
        addView(note)
    }

    /** Shows the names of another animal. */
    fun reload() {
        names.setText(brain.settings.names)
        note.setText(R.string.names_help)
    }

    private fun save() {
        val ok = brain.rename(names.text.toString())
        note.setText(if (ok) R.string.names_saved else R.string.names_bad)
    }
}
