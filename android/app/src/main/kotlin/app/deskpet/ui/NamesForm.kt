package app.deskpet.ui

import android.content.Context
import android.graphics.Typeface
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import app.deskpet.R
import app.deskpet.core.Brain

/** Edits the names the pet wakes up to. */
class NamesForm(context: Context, private val brain: Brain) : LinearLayout(context) {
    private val names = EditText(context).apply {
        setText(brain.settings.names)
        contentDescription = context.getString(R.string.names)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_ACTION_DONE
        typeface = Typeface.MONOSPACE
        textSize = 15f
        setTextColor(context.getColor(R.color.ink))
        setOnEditorActionListener { _, _, _ -> save(); false }
    }
    private val note = context.text(context.getString(R.string.names_help), 13f, R.color.muted)

    init {
        orientation = VERTICAL
        addView(context.text(context.getString(R.string.names)))
        addView(context.row("", context.link(context.getString(R.string.save), ::save)).apply {
            removeViewAt(0)
            addView(names, 0, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        })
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
