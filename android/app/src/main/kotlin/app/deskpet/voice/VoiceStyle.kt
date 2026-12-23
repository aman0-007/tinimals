package app.deskpet.voice

import androidx.annotation.StringRes
import app.deskpet.R
import java.util.Locale

/**
 * Who speaks. [voices] and [hindiVoices] are names of Google's natural voices
 * that work on the phone itself; the first one that is installed is used.
 */
enum class VoiceStyle(
    @param:StringRes val label: Int,
    private val language: String = "en-GB",
    private val voices: List<String> = emptyList(),
    private val hindiVoices: List<String> = HINDI_MEN,
    /** 1 is as the voice was recorded; less is deeper and slower. */
    val pitch: Float = 1f,
    val rate: Float = 1f,
) {
    BUTLER(R.string.voice_butler, voices = listOf("en-gb-x-rjs-local", "en-gb-x-gbd-local", "en-gb-x-gbb-local"), pitch = 0.9f, rate = 0.97f),
    BRITISH_MAN(R.string.voice_british_man, voices = listOf("en-gb-x-gbb-local", "en-gb-x-gbd-local", "en-gb-x-rjs-local")),
    AMERICAN_MAN(R.string.voice_american_man, "en-US", listOf("en-us-x-iom-local", "en-us-x-iol-local", "en-us-x-tpd-local")),
    INDIAN_MAN(R.string.voice_indian_man, "en-IN", listOf("en-in-x-end-local", "en-in-x-ene-local")),
    BRITISH_WOMAN(R.string.voice_british_woman, voices = listOf("en-gb-x-gba-local", "en-gb-x-gbc-local", "en-gb-x-gbg-local"), hindiVoices = HINDI_WOMEN),
    SILENT(R.string.voice_silent);

    fun voicesFor(text: String) = if (text.isHindi()) hindiVoices else voices

    /** For when none of the voices is there. */
    fun languageFor(text: String): Locale = Locale.forLanguageTag(if (text.isHindi()) "hi-IN" else language)

    private fun String.isHindi() = any { it in '\u0900'..'\u097F' }
}

private val HINDI_MEN = listOf("hi-in-x-hid-local", "hi-in-x-hie-local")
private val HINDI_WOMEN = listOf("hi-in-x-hia-local", "hi-in-x-hic-local")
