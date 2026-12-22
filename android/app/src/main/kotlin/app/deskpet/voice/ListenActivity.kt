package app.deskpet.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Bundle
import app.deskpet.R
import app.deskpet.brain
import app.deskpet.ui.HelperActivity

/** Open only while the pet listens to a sentence. */
class ListenActivity : HelperActivity(Manifest.permission.RECORD_AUDIO, R.string.need_microphone), Listener.Callback {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        page.contentDescription = getString(R.string.stop_listening)
    }

    @SuppressLint("MissingPermission") // Checked before begin().
    override fun begin() {
        if (intent.getBooleanExtra(SESSION, false)) {
            // The service gets the microphone only while this page is in front.
            page.postDelayed({
                brain.startSession()
                finish()
            }, HANDOVER_MILLIS)
            return
        }
        brain.stopSession()
        brain.listen("")
        brain.listener.start(this)
    }

    override fun onPause() {
        // Unless the session has taken over.
        if (!brain.inSession) {
            brain.listener.cancel()
            brain.listen(null)
        }
        super.onPause()
    }

    override fun onWords(soFar: String) = brain.listen(soFar)

    override fun onSentence(texts: List<String>) {
        brain.obey(texts)
        finish()
    }

    override fun onFailure(reason: Int) = fail(reason)

    companion object {
        private const val SESSION = "session"
        private const val HANDOVER_MILLIS = 300L

        /** Listens to one sentence, or starts a [session]. */
        fun open(context: Context, session: Boolean = false) = context.startActivity(
            Intent(context, ListenActivity::class.java)
                .putExtra(SESSION, session)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
