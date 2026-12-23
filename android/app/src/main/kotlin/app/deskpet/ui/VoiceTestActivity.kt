package app.deskpet.ui

import android.Manifest.permission.RECORD_AUDIO
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.annotation.StringRes
import app.deskpet.R
import app.deskpet.brain
import app.deskpet.voice.Listener
import app.deskpet.voice.SpokenLanguage

/** Has the user read out sentences, and shows how each was heard and understood. Nothing is carried out. */
class VoiceTestActivity : Activity(), Listener.Callback {
    private val sentences by lazy {
        resources.getStringArray(if (brain.settings.language == SpokenLanguage.HINDI) R.array.test_hindi else R.array.test_english)
    }
    private val sentence by lazy { bigText("") }
    private val heard by lazy { text(getString(R.string.test_help), 14f, R.color.muted) }
    private val control: TextView by lazy { button(R.string.test_start) { if (isRunning) pause() else start() } }
    private val copy by lazy { button(R.string.test_copy, ::copyResults).apply { visibility = View.GONE } }
    private val score by lazy { text("", bold = true) }
    private val results by lazy { column {} }
    private val report = mutableListOf<String>()
    private var at = 0
    private var right = 0
    private var isRunning = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        showPage(
            column {
                addView(card(R.string.voice_test) {
                    addView(sentence)
                    addView(heard)
                    addView(control)
                })
                addView(card(R.string.test_results) {
                    addView(score)
                    addView(results)
                    addView(copy)
                })
            },
        )
        showSentence()
    }

    override fun onPause() {
        pause()
        super.onPause()
    }

    private fun start() {
        if (checkSelfPermission(RECORD_AUDIO) != PERMISSION_GRANTED) return requestPermissions(arrayOf(RECORD_AUDIO), 0)
        if (at == sentences.size) restart()
        isRunning = true
        control.setText(R.string.test_pause)
        brain.isLent = true
        brain.listen("")
        brain.silencer.start()
        listen()
    }

    private fun pause() {
        if (!isRunning) return
        isRunning = false
        heard.setText(R.string.test_help)
        control.setText(if (at == sentences.size) R.string.test_again else R.string.test_start)
        brain.listener.cancel()
        brain.silencer.stop()
        brain.listen(null)
        brain.isLent = false
    }

    private fun restart() {
        at = 0
        right = 0
        report.clear()
        results.removeAllViews()
        copy.visibility = View.GONE
        showSentence()
    }

    private fun showSentence() {
        sentence.text = sentences.getOrNull(at)?.let { "“$it”" } ?: getString(R.string.test_done)
        score.text = getString(R.string.test_score, right, at)
    }

    @SuppressLint("MissingPermission") // Checked in start().
    private fun listen() {
        heard.setText(R.string.test_speak)
        brain.listener.start(this)
    }

    override fun onWords(soFar: String) {
        heard.text = soFar
    }

    override fun onSentence(texts: List<String>) {
        val wanted = sentences[at]
        val isRight = brain.understands(wanted, texts)
        note(wanted, texts.first(), isRight)
        if (isRight) right++
        next()
    }

    override fun onNothing(heardSound: Boolean, code: Int) {
        note(sentences[at], null, false)
        next()
    }

    override fun onFailure(@StringRes reason: Int) {
        pause()
        heard.setText(reason)
    }

    private fun note(wanted: String, words: String?, isRight: Boolean) {
        val line = "${if (isRight) "✓" else "✗"} $wanted\n   ${words ?: getString(R.string.test_nothing)}"
        report += line
        if (isRight || words == null) return results.addView(text(line, 14f), 0)
        lateinit var teach: TextView
        teach = link(getString(R.string.teach)) {
            teach.setText(if (brain.teach(words, wanted)) R.string.taught else R.string.cannot_teach)
            teach.isEnabled = false
        }
        results.addView(row(line, teach), 0)
    }

    private fun next() {
        at++
        showSentence()
        copy.visibility = View.VISIBLE
        if (at == sentences.size) return pause()
        // Time to read the next one.
        control.postDelayed({ if (isRunning) listen() }, READING_MILLIS)
    }

    private fun copyResults() {
        val words = (listOf(score.text.toString()) + report).joinToString("\n")
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(getString(R.string.voice_test), words))
    }

    private companion object {
        const val READING_MILLIS = 900L
    }
}
