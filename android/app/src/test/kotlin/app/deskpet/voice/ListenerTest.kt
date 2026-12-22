package app.deskpet.voice

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import app.deskpet.brain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowSpeechRecognizer

/** What becomes of the answers of the phone's speech recognition. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ListenerTest : Listener.Callback {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val heard = mutableListOf<String>()
    private val recognizer get() = Shadow.extract<ShadowSpeechRecognizer>(ShadowSpeechRecognizer.getLatestSpeechRecognizer())

    override fun onWords(soFar: String) { heard += "$soFar..." }
    override fun onSentence(texts: List<String>) { heard += texts.joinToString("/") }
    override fun onNothing(heardSound: Boolean, code: Int) { heard += "nothing $code" }
    override fun onFailure(reason: Int) { heard += "failure" }

    @Before
    fun setUp() {
        val service = ComponentName("com.example.speech", "Speech")
        shadowOf(context.packageManager).run {
            addServiceIfNotPresent(service)
            addIntentFilterForService(service, IntentFilter(RecognitionService.SERVICE_INTERFACE))
        }
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.RECORD_AUDIO)
    }

    private fun start() {
        Listener(context).start(this)
        shadowOf(context.mainLooper).idle()
    }

    private fun words(vararg texts: String) =
        Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(*texts)) }

    @Test
    fun `asks for nothing that made phones deaf`() {
        start()
        assertEquals(
            setOf(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.EXTRA_LANGUAGE, RecognizerIntent.EXTRA_PARTIAL_RESULTS),
            recognizer.lastRecognizerIntent.extras!!.keySet(),
        )
    }

    @Test
    fun `passes on every version of a sentence`() {
        start()
        recognizer.triggerOnResults(words("go bag", "go back", ""))
        assertEquals(listOf("go bag/go back"), heard)
    }

    @Test
    fun `keeps the words when the end comes up empty`() {
        start()
        recognizer.triggerOnPartialResults(words("go"))
        recognizer.triggerOnPartialResults(words("go back"))
        recognizer.triggerOnPartialResults(words(""))
        recognizer.triggerOnError(SpeechRecognizer.ERROR_NO_MATCH)
        start()
        recognizer.triggerOnPartialResults(words("go home"))
        recognizer.triggerOnResults(Bundle())
        start()
        recognizer.triggerOnError(SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
        assertEquals(listOf("go...", "go back...", "go back", "go home...", "go home", "nothing 6"), heard)
    }

    @Test
    fun `the page listens twice before it gives up`() {
        val brain = context.brain
        brain.isVisible = true
        val page = Robolectric.buildActivity(ListenActivity::class.java, Intent()).setup().get()
        shadowOf(context.mainLooper).idle()
        recognizer.triggerOnError(SpeechRecognizer.ERROR_NO_MATCH)
        shadowOf(context.mainLooper).idle()
        assertFalse(page.isFinishing)
        recognizer.triggerOnError(SpeechRecognizer.ERROR_NO_MATCH)
        assertTrue(page.isFinishing)
        assertTrue(brain.speech!!.text, brain.speech!!.text.contains("(code 7)"))
    }
}
