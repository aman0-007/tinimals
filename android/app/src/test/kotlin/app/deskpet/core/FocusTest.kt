package app.deskpet.core

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.IntentFilter
import android.os.Bundle
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import app.deskpet.R
import app.deskpet.voice.VoiceStyle
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowSpeechRecognizer
import java.time.Duration

/** Focus mode, as the microphone hears it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FocusTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private var now = 1_797_931_800_000L
    private val brain = Brain(context, clock = { now })
    private val said get() = brain.speech?.text.orEmpty()

    private fun pass(millis: Long = 100) {
        now += millis
        shadowOf(context.mainLooper).idleFor(Duration.ofMillis(millis))
        brain.step(millis / 1000f)
        shadowOf(context.mainLooper).idle()
    }

    private fun words(text: String) = Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text)) }

    /** The words so far, and then the whole sentence. */
    private fun hear(text: String) {
        val recognizer = Shadow.extract<ShadowSpeechRecognizer>(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        recognizer.triggerOnPartialResults(words(text))
        pass()
        heard = said
        recognizer.triggerOnResults(words(text))
        pass()
    }
    private var heard = ""

    private fun start(single: Boolean) {
        val service = ComponentName("com.example.speech", "Speech")
        shadowOf(context.packageManager).run {
            addServiceIfNotPresent(service)
            addIntentFilterForService(service, IntentFilter(RecognitionService.SERVICE_INTERFACE))
        }
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.RECORD_AUDIO)
        // It would close the microphone while it speaks.
        brain.settings.voice = VoiceStyle.SILENT
        brain.isVisible = true
        brain.mayHear = true
        brain.startListening(single)
        pass()
    }

    @After
    fun end() {
        brain.stopListening()
        brain.endFocus()
        brain.isVisible = false
    }

    @Test
    fun `hears nothing but the end of it`() {
        start(single = false)
        hear("start focus mode for 30 minutes")
        assertTrue(brain.status().isFocusing)
        assertTrue(said, said.startsWith("Focus starts in"))
        repeat(80) { pass() }
        for (text in listOf("flip a coin", "what time is it", "stop", "stop listening")) {
            hear(text)
            assertTrue("$text: $heard, $said", heard.startsWith("Focus ") && said.startsWith("Focus "))
        }
        assertTrue("goes on listening", brain.inSession && brain.picture.coin < 0)
        hear("stop focus mode")
        assertFalse(brain.status().isFocusing)
        assertEquals("Focus mode is off", said)
        hear("flip a coin")
        assertTrue(brain.picture.coin >= 0)
    }

    @Test
    fun `explains itself to whoever calls it meanwhile`() {
        start(single = true)
        hear("code with me for 10 minutes")
        repeat(80) { pass() }
        brain.startListening(single = true)
        pass()
        hear("flip a coin")
        assertEquals(context.getString(R.string.focus_is_on), said)
        assertTrue(brain.picture.coin < 0 && !brain.isListening && brain.status().isFocusing)
    }

    @Test
    fun `calls a break when the time is over`() {
        start(single = false)
        hear("focus mode for 10 seconds")
        repeat(200) { pass() }
        assertTrue(said, said.startsWith("Time's up! You focused for 10 seconds. Take a break"))
        assertFalse(brain.status().isFocusing)
        hear("stop")
        assertEquals(null, brain.status().ringing)
    }
}
