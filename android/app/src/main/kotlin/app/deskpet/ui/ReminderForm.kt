package app.deskpet.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import app.deskpet.R
import app.deskpet.core.Brain

/** A text box that explains what it understood while you type. */
@SuppressLint("ViewConstructor")
class ReminderForm(context: Context, private val brain: Brain, private val onAdded: () -> Unit) : LinearLayout(context) {
    private val input = EditText(context).apply {
        setHint(R.string.reminder_hint)
        typeface = Typeface.MONOSPACE
        setTextColor(context.getColor(R.color.ink))
        setHintTextColor(context.getColor(R.color.faded))
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        imeOptions = EditorInfo.IME_ACTION_DONE
        addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(text: Editable) = explain(text.toString())
            override fun beforeTextChanged(text: CharSequence, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(text: CharSequence, start: Int, before: Int, count: Int) = Unit
        })
        setOnEditorActionListener { _, _, _ ->
            submit()
            true
        }
    }
    private val preview = context.text(context.getString(R.string.reminder_examples), 13f, R.color.muted)

    init {
        orientation = VERTICAL
        addView(input)
        addView(preview.apply { setPadding(dp(4), 0, 0, dp(8)) })
        addView(context.button(R.string.add) { submit() })
    }

    fun focusInput() = input.requestFocus()

    private fun explain(text: String) {
        val answer = if (text.isBlank()) null else brain.preview(text)
        preview.text = answer?.run { this.text ?: error } ?: context.getString(R.string.reminder_examples)
    }

    private fun submit() {
        val answer = brain.add(input.text.toString())
        if (answer.error != null) {
            preview.text = answer.error
        } else {
            input.text.clear()
            onAdded()
        }
    }
}
