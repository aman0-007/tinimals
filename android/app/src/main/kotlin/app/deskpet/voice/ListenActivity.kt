package app.deskpet.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import app.deskpet.R
import app.deskpet.brain
import app.deskpet.ui.HelperActivity

/**
 * Gets the microphone for the pet's service, which Android allows only while a
 * page is in front. It closes at once: the app below has to stay in reach of
 * whatever the pet is still doing there.
 */
class ListenActivity : HelperActivity(Manifest.permission.RECORD_AUDIO, R.string.need_microphone) {
    override fun begin() {
        page.postDelayed({
            brain.startListening(single = !intent.getBooleanExtra(SESSION, false))
            finish()
        }, HANDOVER_MILLIS)
    }

    companion object {
        private const val SESSION = "session"
        private const val HANDOVER_MILLIS = 300L

        /** Listens to one sentence, or starts a [session]. No page is needed once the service may hear. */
        fun open(context: Context, session: Boolean = false) {
            if (context.brain.mayHear) return context.brain.startListening(single = !session)
            context.startActivity(
                Intent(context, ListenActivity::class.java)
                    .putExtra(SESSION, session)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}
