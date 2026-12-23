package app.deskpet.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import java.util.Locale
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
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowTextToSpeech

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PetVoiceTest {
    private val voice = PetVoice(RuntimeEnvironment.getApplication() as Context)
    private var ended = 0

    private fun install(name: String, vararg features: String) = ShadowTextToSpeech.addVoice(
        Voice(name, Locale.UK, Voice.QUALITY_HIGH, Voice.LATENCY_LOW, false, features.toSet()),
    )

    private fun speak(text: String, style: VoiceStyle = VoiceStyle.BUTLER): TextToSpeech {
        voice.speak(text, style) { ended++ }
        val speech = ShadowTextToSpeech.getLastTextToSpeechInstance()
        Shadow.extract<ShadowTextToSpeech>(speech).getOnInitListener().onInit(TextToSpeech.SUCCESS)
        ShadowLooper.idleMainLooper()
        return speech
    }

    @Test
    fun `uses the first voice that is really on the phone`() {
        install("en-gb-x-rjs-local", TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
        install("en-gb-x-gbd-local")
        val speech = speak("Good evening 🎉 it is 24° outside")
        assertEquals("en-gb-x-gbd-local", speech.voice.name)
        assertEquals("Good evening it is 24° outside", shadowOf(speech).lastSpokenText)
        assertFalse(voice.isMissing)
    }

    @Test
    fun `falls back to the language, and says so`() {
        speak("नमस्ते")
        assertTrue(voice.isMissing)
        assertEquals("hi-IN", VoiceStyle.BUTLER.languageFor("नमस्ते").toLanguageTag())
    }

    @Test
    fun `always tells when it ends, and lets the engine go`() {
        val speech = speak("One moment")
        ShadowLooper.idleMainLooper()
        voice.stop()
        assertEquals(1, ended)
        voice.speak("Nothing", VoiceStyle.SILENT) { ended++ }
        voice.speak("🎉", VoiceStyle.BUTLER) { ended++ }
        assertEquals(3, ended)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertTrue(shadowOf(speech).isShutdown)
    }
}
