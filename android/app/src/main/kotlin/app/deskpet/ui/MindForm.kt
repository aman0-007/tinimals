package app.deskpet.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.InputType
import android.widget.LinearLayout
import app.deskpet.R
import app.deskpet.core.Brain
import app.deskpet.mind.Trouble

/** Asks for the user's own key to Gemini, which stays on this phone. */
class MindForm(context: Context, private val brain: Brain) : LinearLayout(context) {
    private val key = context.field(brain.settings.mindKey, context.getString(R.string.mind_key), ::save).apply {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
    }
    private val note = context.text(stateNow(), 13f, R.color.muted)

    init {
        orientation = VERTICAL
        addView(context.text(context.getString(R.string.mind_help), 14f))
        addView(context.link(context.getString(R.string.mind_get_key)) {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(KEYS)))
        })
        addView(context.text(context.getString(R.string.mind_key)))
        addView(context.fieldRow(key, ::save))
        addView(note)
        addView(context.toggle(R.string.mind_looks, brain.settings.mindLooks == true) { brain.settings.mindLooks = it })
        addView(context.toggle(R.string.mind_sees, brain.settings.mindSees == true) { brain.settings.mindSees = it })
        addView(context.text(context.getString(R.string.mind_sees_help), 13f, R.color.muted))
    }

    private fun stateNow() = context.getString(if (brain.settings.mindKey.isEmpty()) R.string.mind_off else R.string.mind_on)

    private fun save() {
        note.setText(R.string.mind_trying)
        brain.setMindKey(key.text.toString()) { trouble ->
            note.text = if (trouble == null) stateNow() else context.getString(messageOf(trouble))
        }
    }

    companion object {
        private const val KEYS = "https://aistudio.google.com/apikey"

        fun messageOf(trouble: Trouble) = when (trouble) {
            Trouble.KEY -> R.string.mind_wrong_key
            Trouble.BUSY -> R.string.mind_busy
            Trouble.OFFLINE -> R.string.mind_offline
        }
    }
}
