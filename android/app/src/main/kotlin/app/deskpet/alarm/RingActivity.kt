package app.deskpet.alarm

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import app.deskpet.R
import app.deskpet.brain
import app.deskpet.ui.PetPortrait
import app.deskpet.ui.bigText
import app.deskpet.ui.button
import app.deskpet.ui.column
import app.deskpet.ui.dp
import app.deskpet.ui.showPage

/** The full-screen alarm, also over the lock screen. */
class RingActivity : Activity() {
    private val refresh = { showRing() }
    private val pet by lazy { PetPortrait(this, brain.character, PetPortrait.HAPPY) }
    private val message by lazy { bigText("") }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        val page = column {
            gravity = Gravity.CENTER
            addView(pet, LinearLayout.LayoutParams(dp(216), dp(180)))
            addView(message.apply { gravity = Gravity.CENTER })
            val wide = LinearLayout.LayoutParams(dp(240), WRAP_CONTENT)
            addView(button(R.string.stop) { brain.dismiss() }, wide)
            addView(button(R.string.snooze) { brain.snooze() }, LinearLayout.LayoutParams(wide))
        }
        showPage(page)
    }

    override fun onStart() {
        super.onStart()
        brain.addListener(refresh)
        showRing()
    }

    override fun onStop() {
        brain.removeListener(refresh)
        super.onStop()
    }

    private fun showRing() {
        val text = brain.status().ringing ?: return finish()
        message.text = text
    }
}
