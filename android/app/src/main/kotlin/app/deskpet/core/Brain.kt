package app.deskpet.core

import android.content.ActivityNotFoundException
import android.content.Context
import android.util.Log
import app.deskpet.R
import app.deskpet.alarm.AlarmScheduler
import app.deskpet.alarm.Notifications
import app.deskpet.alarm.Ringer
import app.deskpet.device.Apps
import app.deskpet.device.Flashlight
import app.deskpet.camera.Darkroom
import app.deskpet.camera.Photo
import app.deskpet.camera.SnapActivity
import app.deskpet.ui.PetPortrait
import app.deskpet.voice.Listener
import app.deskpet.voice.PetVoice
import app.deskpet.voice.WakeWords
import java.io.File

/**
 * The one pet of this app. It keeps reminders going whether or not the pet is
 * on screen; the overlay and the app's screens are views onto it.
 * Main thread only.
 */
class Brain(private val context: Context) {
    val settings = Settings(context)
    private var animal = settings.animal
    var character = Character(context.assets, animal.id)
        private set
    val listener = Listener(context)
    val picture = Picture()
    var speech: Speech? = null
        private set

    /** Set while the pet is out on the screen. */
    var isVisible = false

    /** Shows a new photo. */
    var onPrint: (Photo) -> Unit = {}

    private val file = MemoryFile(File(context.filesDir, "memory.json"))
    private val engine = openEngine()
    private val scheduler = AlarmScheduler(context)
    private val notifications = Notifications(context, settings)
    private val ringer = Ringer(context, settings, notifications)
    private val apps = Apps(context)
    private val darkroom = Darkroom(context)
    private val voice = PetVoice(context)
    private val wakeWords = WakeWords(context.assets.read("wake/pieces.txt").decodeToString())
    private val flashlight = Flashlight(context) {
        engine.setFlashlight(it)
        changed()
    }
    private val listeners = LinkedHashSet<() -> Unit>()

    init {
        applyOptions()
        settings.onChange = {
            changeAnimal()
            applyOptions()
            changed()
        }
        scheduleNext()
    }

    /** [listener] runs after everything the user or a reminder changed. */
    fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: () -> Unit) {
        listeners -= listener
    }

    /** Moves the pet and its reminders on; the result is in [picture] and [speech]. */
    fun step(seconds: Float) {
        val news = engine.step(seconds, isVisible, picture) ?: return
        val before = speech
        speech = news.speech
        news.unseen.forEach(notifications::showNote)
        news.ring?.let(ringer::start)
        speech?.takeIf { it != before && !it.isTicker && !isListening && !ringer.isRinging }
            ?.let { voice.speak(it.text, settings.voice, animal.pitch) }
        if (news.save) save()
        if (news.ring != null) listeners.toList().forEach { it() }
    }

    /** Checks the reminders after an alarm, a reboot or a clock change. */
    fun wake() {
        step(0f)
        scheduleNext()
    }

    fun status() = engine.status()

    fun save() {
        file.write(engine.memory())
        scheduleNext()
    }

    // Moving the pet.
    fun setScreen(area: Area, scale: Int) = engine.setScreen(area, scale)
    fun setBattery(percent: Int, charging: Boolean) = engine.setBattery(percent, charging)
    fun hold(on: Boolean) = engine.hold(on)
    fun grab(x: Float, y: Float) = engine.grab(x, y)
    fun drag(x: Float, y: Float) = engine.drag(x, y)
    fun release(vx: Float, vy: Float) = engine.release(vx, vy)
    fun peek() = act { engine.peek() }
    fun toggleSleep() = act { engine.toggleSleep() }

    /** A tap on the pet: silences it if it rings, pets it otherwise. */
    fun poke() = if (ringer.isRinging) dismiss() else act { engine.poke() }

    // Talking and playing.
    val isFlashlightOn get() = flashlight.isOn

    fun flipCoin() = act { engine.flipCoin() }
    fun say(text: String) = act { engine.say(text) }

    fun toggleFlashlight() {
        if (!flashlight.set(!flashlight.isOn)) say(context.getString(R.string.no_flashlight))
    }

    /** True while the microphone belongs to a conversation. */
    var isListening = false
        private set

    /** The names to wake up to in the model's spelling, or null to not listen. */
    val wakeWord get() = if (settings.wakeByName && !isListening) wakeWords.encode(settings.names) else null

    /** Returns false if the wake-word model cannot listen for these [names]. */
    fun rename(names: String): Boolean {
        val isUsable = wakeWords.encode(names) != null
        if (isUsable) settings.names = names.trim()
        return isUsable
    }

    fun aim() {
        darkroom.warmUp()
        act { engine.aim() }
    }

    /** The camera took [jpeg]: saves it, and shows a print of it. */
    fun develop(jpeg: ByteArray) {
        val stamp = if (settings.watermark) character.picture(PetPortrait.SITTING) else null
        darkroom.develop(jpeg, stamp, context.getString(animal.label)) { photo ->
            if (photo != null) onPrint(photo) else say(context.getString(R.string.photo_not_saved))
        }
        act {
            engine.say(context.getString(R.string.photo_taken))
            engine.snap()
        }
    }

    fun listen(words: String?) {
        if (words != null && !isListening) voice.stop()
        isListening = words != null
        engine.listen(words)
        changed()
    }

    fun obey(text: String) {
        isListening = false
        val apps = apps.list()
        when (val deed = act { engine.obey(text, apps.map { it.name }) }) {
            is Deed.OpenApp -> open(apps[deed.index])
            is Deed.Flashlight -> if (!flashlight.set(deed.on)) say(context.getString(R.string.no_flashlight))
            is Deed.TakePhoto -> SnapActivity.open(context, deed.selfie)
            Deed.Hide -> settings.enabled = false
            null -> {}
        }
        // "Stop" silences the sound too.
        if (ringer.isRinging && engine.status().ringing == null) ringer.stop()
    }

    private fun open(app: Apps.App) = try {
        context.startActivity(app.open)
    } catch (e: ActivityNotFoundException) {
        Log.w("Deskpet", "It was just uninstalled", e)
        say(context.getString(R.string.cannot_open))
    }

    // Reminders.
    fun preview(text: String) = engine.preview(text)
    fun add(text: String) = act { engine.add(text) }
    fun startTimer(minutes: Int) = act { engine.startTimer(minutes) }
    fun remove(index: Int) = act { engine.remove(index) }
    fun togglePomodoro() = act { engine.togglePomodoro() }
    fun toggleStopwatch() = act { engine.toggleStopwatch() }

    fun dismiss() = act {
        ringer.stop()
        engine.dismiss()
    }

    fun snooze() = act {
        ringer.stop()
        engine.snooze()
    }

    private fun <T> act(action: () -> T): T = action().also {
        save()
        changed()
    }

    private fun changed() {
        step(0f)
        listeners.toList().forEach { it() }
    }

    private fun changeAnimal() {
        if (settings.animal == animal) return
        animal = settings.animal
        character = Character(context.assets, animal.id)
        engine.change(character.manifest, character.sheet)
    }

    private fun applyOptions() = engine.setOptions(settings.paused, settings.stayWhereDropped)

    private fun scheduleNext() = engine.status().let { scheduler.schedule(it.dueMillis, it.dueIsAlarm) }

    private fun openEngine() = try {
        Engine(character.manifest, character.sheet, file.read())
    } catch (e: IllegalArgumentException) {
        Log.e("Deskpet", "Starting fresh, the old memory is kept aside", e)
        file.setAside()
        Engine(character.manifest, character.sheet, "")
    }
}
