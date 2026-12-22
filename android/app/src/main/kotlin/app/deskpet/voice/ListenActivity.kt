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
        brain.listen("")
        brain.listener.start(this)
    }

    override fun onPause() {
        brain.listener.cancel()
        brain.listen(null)
        super.onPause()
    }

    override fun onWords(soFar: String) = brain.listen(soFar)

    override fun onSentence(text: String) {
        brain.obey(text)
        finish()
    }

    override fun onFailure(reason: Int) = fail(reason)

    companion object {
        fun open(context: Context) =
            context.startActivity(Intent(context, ListenActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
