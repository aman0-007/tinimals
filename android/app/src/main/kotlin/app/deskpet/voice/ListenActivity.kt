package app.deskpet.voice

import android.Manifest.permission.RECORD_AUDIO
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Bundle
import android.view.View
import app.deskpet.R
import app.deskpet.brain

/**
 * Invisible, and open only while the fox listens. Android lets an app use the
 * microphone only while one of its pages is in front. A tap anywhere cancels.
 */
class ListenActivity : Activity(), Listener.Callback {
    private var asked = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        asked = state?.getBoolean(ASKED) ?: false
        setContentView(View(this).apply {
            contentDescription = getString(R.string.stop_listening)
            setOnClickListener { finish() }
        })
    }

    override fun onSaveInstanceState(state: Bundle) {
        super.onSaveInstanceState(state)
        state.putBoolean(ASKED, asked)
    }

    override fun onResume() {
        super.onResume()
        when {
            checkSelfPermission(RECORD_AUDIO) == PERMISSION_GRANTED -> {
                brain.listen("")
                brain.listener.start(this)
            }
            !asked -> {
                asked = true
                requestPermissions(arrayOf(RECORD_AUDIO), 0)
            }
            else -> {
                brain.say(getString(R.string.need_microphone))
                finish()
            }
        }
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

    override fun onFailure(reason: Int) {
        brain.say(getString(reason))
        finish()
    }

    companion object {
        private const val ASKED = "asked"

        fun open(context: Context) =
            context.startActivity(Intent(context, ListenActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
