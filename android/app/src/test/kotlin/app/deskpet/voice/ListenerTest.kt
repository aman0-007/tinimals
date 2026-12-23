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
import app.deskpet.ui.HelperActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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
        Listener(context) { SpokenLanguage.ENGLISH }.start(this)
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
    fun `keeps what was heard before the connection broke, if it was all`() {
        start()
        recognizer.triggerOnPartialResults(words("go back"))
        recognizer.triggerOnEndOfSpeech()
        recognizer.triggerOnError(SpeechRecognizer.ERROR_NETWORK)
        start()
        recognizer.triggerOnPartialResults(words("yes"))
        recognizer.triggerOnError(SpeechRecognizer.ERROR_NETWORK)
        start()
        recognizer.triggerOnPartialResults(words("open maps"))
        recognizer.triggerOnResults(words("open naps"))
        assertEquals(listOf("go back...", "go back", "yes...", "failure", "open maps...", "open naps/open maps"), heard)
    }

    private val brain get() = context.brain
    private val said get() = brain.speech?.text.orEmpty()

    private fun pass(millis: Long = 0) = shadowOf(context.mainLooper).idleFor(java.time.Duration.ofMillis(millis))

    private fun listen(single: Boolean) {
        brain.isVisible = true
        brain.startListening(single)
        pass()
    }

    @Test
    fun `the page only fetches the microphone, and listens twice before it gives up`() {
        brain.isVisible = true
        val page = Robolectric.buildActivity(ListenActivity::class.java, Intent()).setup().get()
        assertTrue(HelperActivity.isInFront)
        pass(400)
        assertTrue("out of the way at once", page.isFinishing)
        assertTrue(brain.isListening && !brain.inSession)
        recognizer.triggerOnError(SpeechRecognizer.ERROR_NO_MATCH)
        pass()
        assertTrue(brain.isListening)
        recognizer.triggerOnError(SpeechRecognizer.ERROR_NO_MATCH)
        assertFalse(brain.isListening)
        assertTrue(said, said.contains("(code 7)"))
    }

    @Test
    fun `listens on before it does what was said`() {
        brain.settings.voice = VoiceStyle.SILENT
        listen(single = false)
        val first = recognizer
        recognizer.triggerOnResults(words("what time is it"))
        // With nothing set up anew.
        pass()
        recognizer.triggerOnPartialResults(words("what about"))
        assertSame(first, recognizer)
        assertEquals("what about...", said)
        recognizer.triggerOnEndOfSpeech()
        assertEquals("what about", said)
        brain.stopListening()
    }

    @Test
    fun `listens until it is told to stop`() {
        listen(single = false)
        repeat(60) {
            pass(10_000)
            recognizer.triggerOnError(SpeechRecognizer.ERROR_NO_MATCH)
        }
        pass()
        assertTrue("ten quiet minutes later", brain.inSession)
        recognizer.triggerOnResults(words("stop listening"))
        pass()
        assertFalse(brain.isListening)
    }

    @Test
    fun `listens from the start, through taps, calls and locked screens, until it is told to stop`() {
        brain.isVisible = true
        brain.resumeListening()
        assertFalse("not without the microphone", brain.isListening)
        brain.mayHear = true
        brain.resumeListening()
        assertTrue(brain.inSession)
        brain.poke()
        assertTrue("a tap is only a tap", brain.inSession)
        brain.isInCall = true
        assertFalse(brain.isListening)
        brain.resumeListening()
        assertFalse("the call comes first", brain.isListening)
        brain.isInCall = false
        assertTrue(brain.inSession)
        brain.pauseListening()
        brain.resumeListening()
        assertTrue(brain.inSession)
        pass()
        recognizer.triggerOnResults(words("stop listening"))
        pass()
        brain.resumeListening()
        assertFalse(brain.isListening)
        brain.startListening()
        assertTrue(brain.inSession && brain.settings.listening)
        brain.stopListening()
        brain.mayHear = false
    }

    @Test
    fun `leaves the talk of others alone`() {
        brain.settings.voice = VoiceStyle.SILENT
        listen(single = false)
        pass(70_000)
        recognizer.triggerOnPartialResults(words("my aunt went to the market"))
        assertEquals("", said)
        recognizer.triggerOnResults(words("my aunt went to the market"))
        pass()
        assertEquals("", said)
        recognizer.triggerOnResults(words("what time is it"))
        pass()
        assertTrue(said, said.startsWith("It's "))
        recognizer.triggerOnResults(words("my aunt went to the market"))
        pass()
        assertTrue("just talked to", said.startsWith("I heard"))
        brain.stopListening()
    }

    @Test
    fun `goes on trying when the internet is gone`() {
        listen(single = false)
        repeat(40) {
            recognizer.triggerOnError(SpeechRecognizer.ERROR_NETWORK)
            pass(31_000)
        }
        assertTrue(brain.inSession)
        recognizer.triggerOnResults(words("stop listening"))
        pass()
        assertFalse(brain.isListening)
    }

    @Test
    fun `hurries with a clear request, but not with the beginning of another`() {
        listen(single = false)
        recognizer.triggerOnPartialResults(words("stop"))
        pass(300)
        recognizer.triggerOnPartialResults(words("stop listening to"))
        pass(2000)
        assertTrue(brain.inSession)
        recognizer.triggerOnPartialResults(words("stop listening"))
        pass(700)
        assertFalse(brain.inSession)
    }

    @Test
    fun `asks what was meant`() {
        listen(single = true)
        recognizer.triggerOnResults(words("show number plate"))
        assertEquals("Did you mean \"show numbers\"?", brain.question)
        brain.answer(true)
        assertNull(brain.question)
        assertEquals(listOf("show number plate → show numbers"), brain.status().lessons)
    }
}
