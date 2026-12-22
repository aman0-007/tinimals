package app.deskpet.ui

import android.app.Activity
import android.os.Bundle
import android.view.WindowManager
import app.deskpet.R
import app.deskpet.brain

/** The small box for typing a reminder over any app. */
class QuickAddActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val form = ReminderForm(this, brain) { finish() }
        setContentView(card(R.string.what_to_remember) { addView(form) })
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        form.focusInput()
    }
}
