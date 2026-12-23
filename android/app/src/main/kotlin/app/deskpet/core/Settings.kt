package app.deskpet.core

import android.content.Context
import androidx.annotation.StringRes
import app.deskpet.R
import app.deskpet.device.Place
import app.deskpet.voice.SpokenLanguage
import app.deskpet.voice.VoiceStyle
import kotlin.math.roundToInt
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** [factor] is how many density-independent pixels one sprite pixel covers. */
enum class PetSize(@param:StringRes val label: Int, private val factor: Float) {
    SMALL(R.string.size_small, 1.2f),
    MEDIUM(R.string.size_medium, 1.8f),
    LARGE(R.string.size_large, 2.6f),
    HUGE(R.string.size_huge, 3.6f);

    /** Whole pixels only, so the pixel art stays sharp. */
    fun scale(density: Float) = (factor * density).roundToInt().coerceAtLeast(1)

    fun next() = entries[(ordinal + 1) % entries.size]
}

/** What the pet does about new messages. */
enum class NewsStyle(@param:StringRes val label: Int) {
    ASK(R.string.news_ask),
    READ(R.string.news_read),
    OFF(R.string.news_off);

    fun next() = entries[(ordinal + 1) % entries.size]
}

/** Where the pet's house stands. */
enum class HomePlace(@param:StringRes val label: Int) {
    NONE(R.string.home_none),
    LEFT(R.string.home_left),
    RIGHT(R.string.home_right);

    fun next() = entries[(ordinal + 1) % entries.size]
}

/** The user's choices. [onChange] runs after each change. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    var onChange: () -> Unit = {}

    /** Whether the pet is out on the screen. */
    var enabled by flag(false)
    var paused by flag(false)
    var stayWhereDropped by flag(false)
    var sound by flag(true)
    var animalSounds by flag(true)
    var hideInLandscape by flag(true)
    var startOnBoot by flag(true)
    var watermark by flag(true)

    /** Whether it listens as long as it is on the screen. Off once the user has said so. */
    var listening by flag(true)
    var announceCalls by flag(true)

    var news: NewsStyle
        get() = NewsStyle.entries.getOrElse(prefs.getInt("news", 0)) { NewsStyle.ASK }
        set(value) {
            prefs.edit().putInt("news", value.ordinal).apply()
            onChange()
        }

    var home by choice("home", HomePlace.entries, HomePlace.LEFT)

    /** Whether the house is there when the pet is not. */
    var homeAlways by flag(false)

    /** Whether other pets come by on their own. */
    var guests by flag(true)

    /** Whether it notices when the phone is shaken or its screen becomes very bright. */
    var senses by flag(true)

    /** Minutes from one glass of water to the next, or 0. */
    var waterMinutes: Int
        get() = prefs.getInt("water", 120)
        set(value) {
            prefs.edit().putInt("water", value).apply()
            onChange()
        }

    /** Whether the pet finds the way itself, rather than Google Maps. */
    var leads by flag(true)

    /** Whether it rides along while a map app shows the way, and says the turns. */
    var ridesAlong by flag(true)
    var saysTurns by flag(true)
    var vehicle by choice("vehicle", Vehicle.entries, Vehicle.MOTORCYCLE)

    /** Whether to wait for one of the [names] to be said. */
    var wakeByName by flag(false)

    /** The user's own key to Gemini, or empty to do without. Never leaves this phone but to Google. */
    var mindKey: String
        get() = prefs.getString("mind key", null).orEmpty()
        set(value) {
            prefs.edit().putString("mind key", value.trim()).apply()
            onChange()
        }

    /** Whether Gemini may see the screen to help there, or null if the user was not asked yet. */
    var mindSees by consent("mind sees")

    /** Whether Gemini may read notifications to tell what matters, or null likewise. */
    var mindReads by consent("mind reads")

    /** Where to look at the weather, or null to leave it. */
    var place: Place?
        get() = prefs.getString("place", null)?.let(Place::parse)
        set(value) {
            prefs.edit().putString("place", value?.toString()).apply()
            onChange()
        }

    var size: PetSize
        get() = PetSize.entries.getOrElse(prefs.getInt("size", -1)) { PetSize.MEDIUM }
        set(value) {
            prefs.edit().putInt("size", value.ordinal).apply()
            onChange()
        }

    var animal: Animal
        get() = Animal.entries.firstOrNull { it.id == prefs.getString("animal", null) } ?: Animal.FOX
        set(value) {
            prefs.edit().putString("animal", value.id).apply()
            onChange()
        }

    /** What the current animal answers to, separated by commas. Each animal keeps its own. */
    var names: String
        get() = prefs.getString(namesKey, null) ?: animal.names
        set(value) {
            prefs.edit().putString(namesKey, value).apply()
            onChange()
        }

    /** The fox was the first, before there were others. */
    private val namesKey get() = if (animal == Animal.FOX) "names" else "names ${animal.id}"

    var voice: VoiceStyle
        get() = VoiceStyle.entries.find { it.name == prefs.getString("speaker", null) }
            // Earlier versions had other voices, but could be silent too.
            ?: if (prefs.getInt("voice", 0) == 2) VoiceStyle.SILENT else VoiceStyle.BUTLER
        set(value) {
            prefs.edit().putString("speaker", value.name).apply()
            onChange()
        }

    var language: SpokenLanguage
        get() = SpokenLanguage.entries.getOrElse(prefs.getInt("language", 0)) { SpokenLanguage.ENGLISH }
        set(value) {
            prefs.edit().putInt("language", value.ordinal).apply()
            onChange()
        }

    /** Whether Gemini may know what the pet remembers about the user, or null likewise. */
    var mindKnows by consent("mind knows")

    /** Whether Gemini may see a photo taken to ask about it, or null likewise. */
    var mindLooks by consent("mind looks")

    private fun consent(key: String) = object : ReadWriteProperty<Settings, Boolean?> {
        override fun getValue(thisRef: Settings, property: KProperty<*>) = if (prefs.contains(key)) prefs.getBoolean(key, false) else null

        override fun setValue(thisRef: Settings, property: KProperty<*>, value: Boolean?) {
            prefs.edit().apply { if (value == null) remove(key) else putBoolean(key, value) }.apply()
            onChange()
        }
    }

    private fun <T : Enum<T>> choice(key: String, all: List<T>, default: T) = object : ReadWriteProperty<Settings, T> {
        override fun getValue(thisRef: Settings, property: KProperty<*>) = all.getOrElse(prefs.getInt(key, default.ordinal)) { default }

        override fun setValue(thisRef: Settings, property: KProperty<*>, value: T) {
            prefs.edit().putInt(key, value.ordinal).apply()
            onChange()
        }
    }

    private fun flag(default: Boolean) = object : ReadWriteProperty<Settings, Boolean> {
        override fun getValue(thisRef: Settings, property: KProperty<*>) = prefs.getBoolean(property.name, default)

        override fun setValue(thisRef: Settings, property: KProperty<*>, value: Boolean) {
            prefs.edit().putBoolean(property.name, value).apply()
            onChange()
        }
    }
}
