package app.deskpet.ui

import android.content.Context
import android.graphics.Typeface
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import androidx.annotation.StringRes
import app.deskpet.R
import app.deskpet.core.Brain

/** Teaches the pet words that it keeps mishearing, and lists what it was taught. */
class LessonsForm(context: Context, private val brain: Brain) : LinearLayout(context) {
    private val heard = field(R.string.lesson_heard)
    private val meant = field(R.string.lesson_meant)
    private val note = context.text(context.getString(R.string.lessons_help), 13f, R.color.muted)
    private val lessons = context.column {}
    private var shown = emptyList<String>()

    init {
        orientation = VERTICAL
        addView(context.text(context.getString(R.string.lessons)))
        addView(LinearLayout(context).apply {
            val share = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            addView(heard, share)
            addView(meant, LayoutParams(share))
            addView(context.link(context.getString(R.string.save), ::save))
        })
        addView(note)
        addView(lessons)
    }

    fun show(taught: List<String>) {
        if (taught == shown) return
        shown = taught
        lessons.removeAllViews()
        taught.forEachIndexed { index, words ->
            val remove = context.link("✕") { brain.unteach(index) }
            remove.contentDescription = context.getString(R.string.remove, words)
            lessons.addView(context.row(words, remove))
        }
    }

    private fun save() {
        val isTaught = brain.teach(heard.text.toString(), meant.text.toString())
        note.setText(if (isTaught) R.string.taught else R.string.cannot_teach)
        if (!isTaught) return
        heard.text.clear()
        meant.text.clear()
    }

    private fun field(@StringRes label: Int) = EditText(context).apply {
        setHint(label)
        contentDescription = context.getString(label)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_ACTION_DONE
        typeface = Typeface.MONOSPACE
        textSize = 14f
        setTextColor(context.getColor(R.color.ink))
    }
}
