package app.deskpet.core

import app.deskpet.device.Weather
import org.json.JSONArray
import org.json.JSONObject
import java.util.TimeZone

/** Where to draw which sprite, and when to look again. Reused for every step. */
class Picture {
    internal val raw = FloatArray(17)
    val left get() = raw[0]
    val top get() = raw[1]
    val sprite get() = raw[2].toInt()
    val flipped get() = raw[3] != 0f
    val waitMillis get() = raw[4].toLong()

    /** Brightness of the headlamp from 1 to 3, or 0 without one. */
    val lamp get() = raw[5].toInt()

    /** Cell of the coin sheet or, counted on from there, of toys.png; -1 for nothing. */
    val coin get() = raw[6].toInt()

    /** How far the coin is above the pet, in sprite pixels. */
    val coinHeight get() = raw[7]
    /** Cell of sky.png, or -1 for none. */
    val sky get() = raw[10].toInt()
    /** Cell of home.png, or -1 without it. */
    val home get() = raw[12].toInt()

    /** Another pet that comes by: its sprite, or -1 for nobody. */
    val guest get() = raw[13].toInt()
    val guestLeft get() = raw[14]
    val guestTop get() = raw[15]
    val guestFlipped get() = raw[16] != 0f
    val wears get() = Wears(lamp, raw[8] != 0f, raw[9].toInt(), raw[11].toInt())
}

/** What the bubble shows. A ticker is a running clock that touches pass through, and so is the next turn on the way. */
data class Speech(val text: String, val isTicker: Boolean, val isWay: Boolean = false)

data class Ring(val text: String, val isAlarm: Boolean, /** Worth being read out. */ val isAloud: Boolean)

/** [signature] is true when the pet begins its own special move, [aloud] when the speech is an answer to be heard. [due] is what the user's own rules ask for now. [wantsCompany]: another pet may come by. */
data class News(val speech: Speech?, val ring: Ring?, val unseen: List<String>, val signature: Boolean, val aloud: Boolean, val due: List<String>, val wantsCompany: Boolean, val save: Boolean)

data class Status(
    val feeling: String,
    val doing: String,
    val season: String,
    val energy: Float,
    val joy: Float,
    /** One letter per half hour, see Activity in the Rust core. */
    val today: String,
    val slot: Int,
    val pets: Int,
    val naps: Int,
    /** Of water, today. */
    val glasses: Int,
    val entries: List<String>,
    /** What it was taught, as "heard → meant". */
    val lessons: List<String>,
    /** What the user told it about themselves. */
    val facts: List<String>,
    /** The same, followed by the user's own rules. */
    val notes: List<String>,
    val sleeping: Boolean,
    val pomodoro: String?,
    val isFocusing: Boolean,
    val stopwatch: Boolean,
    val ringing: String?,
    val dueMillis: Long?,
    val dueIsAlarm: Boolean,
)

/** Something spoken that only the app can do. */
sealed interface Deed {
    data class OpenApp(val index: Int) : Deed
    /** Look up how the weather is there. */
    data class Weather(val place: String) : Deed
    /** The same, or null for whichever is in front. */
    data class CloseApp(val index: Int?) : Deed
    data class Flashlight(val on: Boolean) : Deed
    data class TakePhoto(val selfie: Boolean) : Deed
    data object Hide : Deed
    /** Start or stop listening to one sentence after the other. */
    data class Session(val on: Boolean) : Deed
    data class Answer(val yes: Boolean) : Deed
    /** Show this question, and pass on the yes or no. */
    data class Ask(val text: String) : Deed
    /** [isDone]: a sound or a game ended already, so nothing else has to. */
    data class Stop(val isDone: Boolean) : Deed
    /** Tell what other apps reported, or only what matters. */
    data class Inbox(val important: Boolean) : Deed
    /** Answer the latest message. */
    data class Reply(val text: String) : Deed
    data class Call(val pickUp: Boolean) : Deed
    /** Obey [text] as if the user had said it. */
    data class Do(val text: String) : Deed
    data object Brief : Deed
    /** Bring another pet. */
    data object Invite : Deed
    data object EndRoute : Deed
    data class Agenda(val tomorrow: Boolean) : Deed
    /** Answer [question], or say what it is, from what the camera sees. */
    data class LookAt(val question: String) : Deed
    /** Find the answer on the internet. */
    data class LookUp(val question: String) : Deed
    data class Use(val touch: Touch) : Deed
    data class Play(val music: Music) : Deed
    data class Open(val launch: Launch) : Deed
}

/** What to do with the music that some app plays. */
enum class Music { PLAY, PAUSE, NEXT, PREVIOUS }

/** Something to open with words of the user's own, see launch.rs in the Rust core. */
sealed interface Launch {
    enum class Page { WIFI, BLUETOOTH, MOBILE_DATA, HOTSPOT, BATTERY, DISPLAY, SOUND, LOCATION, AIRPLANE }

    /** Index of the app it should be done in, or null for any. */
    val app: Int? get() = null

    data class Search(val text: String, override val app: Int?) : Launch
    data class Play(val text: String, override val app: Int?) : Launch
    /** [by] is null if the user did not say how. [maps]: with the map app rather than the pet. */
    data class Directions(val text: String, val by: Vehicle?, val maps: Boolean) : Launch
    data class Call(val text: String) : Launch
    data class Settings(val page: Page) : Launch
}

/** One thing to do in the app that is open, see touch.rs in the Rust core. */
sealed interface Touch {
    enum class Toward { UP, DOWN, LEFT, RIGHT }
    enum class Far { LITTLE, PAGE, END }

    data class Scroll(val toward: Toward, val far: Far) : Touch

    /** The phone's own buttons. */
    enum class Key {
        BACK, HOME, RECENTS, LAST_APP, NOTIFICATIONS, QUICK_SETTINGS, CLOSE_SHADE, CLOSE_ALL, LOCK, SCREENSHOT, VOLUME_UP,
        VOLUME_DOWN, MUTE, UNMUTE, BRIGHTNESS_UP, BRIGHTNESS_DOWN, SPLIT_SCREEN, POWER_MENU, ALL_APPS,
    }

    enum class Edit { SELECT_ALL, COPY, CUT, PASTE }

    data class Press(val key: Key) : Touch
    /** A label, or a number shown by [Numbers]. */
    data class Tap(val name: String) : Touch
    data class DoubleTap(val name: String) : Touch
    data class Hold(val name: String) : Touch
    data class Zoom(val closer: Boolean) : Touch
    data class Change(val how: Edit) : Touch
    data object Numbers : Touch
    data class Type(val text: String) : Touch
    data class Replace(val old: String, val new: String) : Touch
    /** The words typed last, or [all]. */
    data class Erase(val all: Boolean) : Touch
    data object Enter : Touch
    data object Send : Touch
    data class OpenChat(val person: String) : Touch
    /** Sends the photo or screenshot that was taken last. */
    data class SendPhoto(val person: String) : Touch
    data object ReadLast : Touch
    data object ReadScreen : Touch
    data object NameApp : Touch
}

/** Either the words describing a reminder, or why it was not understood. */
data class Answer(val text: String?, val error: String?)

/**
 * The shared Rust pet. Not thread safe: use it from the main thread only.
 * @throws IllegalArgumentException if the character or memory cannot be read.
 */
class Engine(manifest: String, sheet: ByteArray, memory: String, private val clock: () -> Long = System::currentTimeMillis) {
    private val handle = clock().let { create(manifest, sheet, memory, System.nanoTime(), it, offset(it)) }

    /** Moves on by [seconds]. Returns news only when something changed. */
    fun step(seconds: Float, visible: Boolean, picture: Picture): News? {
        val now = clock()
        return step(handle, seconds, now, offset(now), visible, picture.raw)?.let { readNews(JSONObject(it)) }
    }

    /** Becomes another animal, with the same memory. */
    fun change(manifest: String, sheet: ByteArray) = change(handle, manifest, sheet)

    /** Another animal comes by. */
    fun receive(manifest: String, sheet: ByteArray) = receive(handle, manifest, sheet)

    fun grab(x: Float, y: Float) = grab(handle, x, y)
    fun drag(x: Float, y: Float) = drag(handle, x, y)
    fun release(vx: Float, vy: Float) = run("release", "vx" to vx, "vy" to vy)

    fun setScreen(area: Area, scale: Int) =
        run("screen", "x" to area.left, "y" to area.top, "w" to area.width, "h" to area.height, "scale" to scale)

    fun setOptions(paused: Boolean, stay: Boolean) = run("options", "paused" to paused, "stay" to stay)

    /** The middle of the pet's bed on the screen, or null without a home. */
    fun setHome(x: Int?, facingLeft: Boolean, always: Boolean) = run("home", "x" to (x ?: JSONObject.NULL), "facing_left" to facingLeft, "always" to always)
    fun setWater(minutes: Int) = run("water", "minutes" to minutes)

    /** What a map app shows about the way; nothing once it is over. */
    fun setRoute(lines: List<String>, vehicle: Vehicle, aloud: Boolean, hasPicture: Boolean) =
        run("route", "lines" to JSONArray(lines), "vehicle" to vehicle.name.lowercase(), "aloud" to aloud, "picture" to hasPicture)
    fun shake() = run("shake")
    fun dazzle() = run("dazzle")
    fun sendGuestHome() = run("guest_leaves")
    fun setBattery(percent: Int, charging: Boolean) = run("battery", "percent" to percent, "charging" to charging)
    fun hold(on: Boolean) = run("hold", "on" to on)
    fun poke() = run("poke")
    fun peek() = run("peek")
    fun toggleSleep() = run("toggle_sleep")

    fun preview(text: String) = answer("preview", "text" to text)
    fun add(text: String) = answer("add", "text" to text)
    fun startTimer(minutes: Int) = answer("timer", "minutes" to minutes)
    fun remove(index: Int) = run("remove", "index" to index)
    fun flipCoin() = run("flip_coin")
    fun rollDie() = run("roll_die")
    fun playHands() = run("play_hands")
    fun guessNumber() = run("guess_number")
    fun tellFortune() = run("fortune")
    fun aim() = run("aim")
    fun snap() = run("snap")
    fun setFlashlight(on: Boolean) = run("flashlight", "on" to on)
    fun say(text: String) = run("say", "text" to text)

    /** Shows [words] as heard so far; null when the microphone is off. */
    fun listen(words: String?) = run("listen", "words" to (words ?: JSONObject.NULL))

    /** Shows that it works out what was said. */
    fun think() = run("think")

    /** Does what was said, and returns what is left for the app to do. [texts] are versions of it, the likeliest first. */
    fun obey(texts: List<String>, apps: List<String>): List<Deed> =
        ask("obey", "texts" to JSONArray(texts), "apps" to JSONArray(apps)).optJSONArray("deeds")
            ?.let { deeds -> List(deeds.length()) { readDeed(deeds.get(it)) } }.orEmpty()

    /** Shows that the pet listens to one sentence after the other. */
    fun setSession(on: Boolean) = run("session", "on" to on)

    /** Shows that it is still doing what was asked. */
    fun ponder(on: Boolean) = run("ponder", "on" to on)
    fun setTask(text: String?) = run("task", "text" to (text ?: JSONObject.NULL))

    /** There are numbers on the screen, so that a number alone means a tap. */
    fun setNumbers(on: Boolean) = run("numbers", "on" to on)

    /** Whether [obey] would know what to do with [texts]. */
    fun isSure(texts: List<String>, apps: List<String>) =
        ask("is_sure", "texts" to JSONArray(texts), "apps" to JSONArray(apps)).getBoolean("yes")

    /** Whether [text] is a whole, harmless request that need not wait for more words. */
    fun isClear(text: String) = ask("is_clear", "text" to text).getBoolean("yes")

    /** Whether [texts], versions of one sentence, are understood like [wanted]. */
    fun means(wanted: String, texts: List<String>, apps: List<String>) =
        ask("means", "wanted" to wanted, "texts" to JSONArray(texts), "apps" to JSONArray(apps)).getBoolean("yes")

    /** Takes [heard] as [meant] from now on. Returns false if that makes no sense. */
    fun teach(heard: String, meant: String) = ask("teach", "heard" to heard, "meant" to meant).getBoolean("yes")
    fun unteach(index: Int) = run("unteach", "index" to index)

    /** Forgets one of the notes. */
    fun unnote(index: Int) = run("unnote", "index" to index)
    fun joinWifi() = run("wifi")

    /** What today brings, as far as the pet itself knows. */
    fun briefing() = ask("briefing").getString("text")

    /** Its own special move. */
    fun trick() = run("trick")

    /** The user is back. */
    fun greet() = run("greet")

    /** Music makes the pet dance. */
    fun setMusic(on: Boolean) = run("music", "on" to on)

    /** The weather in the town called [place], or null to forget it. */
    fun setWeather(now: Weather?, place: String) = run("weather", "now" to (now?.json(place) ?: JSONObject.NULL))

    /** Shows for a moment how the weather is in another [place]. */
    fun visit(weather: Weather, place: String) = run("visit", "now" to weather.json(place))

    private fun Weather.json(place: String) =
        JSONObject().put("code", code).put("is_day", isDay).put("celsius", celsius).put("wind", wind).put("place", place)

    fun togglePomodoro() = run("toggle_pomodoro")

    /** Reads or codes along for so long. */
    fun startFocus(minutes: Int) = run("focus", "minutes" to minutes)
    fun endFocus() = run("end_focus")

    /** Whether the user focuses, and [texts] do not ask to end that. */
    fun ignores(texts: List<String>) = ask("ignores", "texts" to JSONArray(texts)).getBoolean("yes")
    fun toggleStopwatch() = run("toggle_stopwatch")
    /** Ends the timer that is shown, or another clock. */
    fun stopClock() = run("stop_clock")
    fun dismiss() = run("dismiss")
    fun snooze() = answer("snooze")

    fun status(): Status = readStatus(ask("status").getJSONObject("status"))
    fun memory(): String = ask("memory").getString("text")

    fun close() = destroy(handle)

    private fun run(name: String, vararg values: Pair<String, Any>) {
        ask(name, *values).text("error")?.let { error("$name: $it") }
    }

    private fun answer(name: String, vararg values: Pair<String, Any>): Answer =
        ask(name, *values).let { Answer(it.text("text"), it.text("error")) }

    private fun ask(name: String, vararg values: Pair<String, Any>): JSONObject {
        val request = JSONObject().put("do", name)
        for ((key, value) in values) request.put(key, value)
        val now = clock()
        return JSONObject(command(handle, request.toString(), now, offset(now)))
    }

    private fun offset(millis: Long) = TimeZone.getDefault().getOffset(millis) / 1000L

    companion object {
        init {
            System.loadLibrary("deskpet")
        }

        /** Which of the [names], one per line, was meant by [wanted]. Works on any thread. */
        @JvmStatic
        external fun choose(wanted: String, names: String): IntArray

        @JvmStatic
        private external fun create(
            manifest: String, sheet: ByteArray, memory: String, seed: Long, millis: Long, offset: Long,
        ): Long

        @JvmStatic
        private external fun change(handle: Long, manifest: String, sheet: ByteArray)

        @JvmStatic
        private external fun receive(handle: Long, manifest: String, sheet: ByteArray)

        @JvmStatic
        private external fun destroy(handle: Long)

        @JvmStatic
        private external fun grab(handle: Long, x: Float, y: Float)

        @JvmStatic
        private external fun drag(handle: Long, x: Float, y: Float)

        @JvmStatic
        private external fun step(
            handle: Long, seconds: Float, millis: Long, offset: Long, visible: Boolean, out: FloatArray,
        ): String?

        @JvmStatic
        private external fun command(handle: Long, json: String, millis: Long, offset: Long): String
    }
}

/** A rectangle in screen pixels. */
data class Area(val left: Int, val top: Int, val width: Int, val height: Int) {
    /** The same, but at least as high as [height] on the screen. */
    fun upTo(height: Int) = minOf(top, height).let { copy(top = it, height = bottom - it) }

    val right get() = left + width
    val bottom get() = top + height
}

private fun JSONObject.text(name: String): String? = if (isNull(name)) null else getString(name)

private fun JSONArray.strings(): List<String> = List(length(), ::getString)

private fun readNews(json: JSONObject) = News(
    speech = json.optJSONObject("speech")?.let { Speech(it.getString("text"), it.getString("kind") != "say", it.getString("kind") == "way") },
    ring = json.optJSONObject("ring")?.let { Ring(it.getString("text"), it.getBoolean("alarm"), it.getBoolean("aloud")) },
    unseen = json.getJSONArray("unseen").strings(),
    signature = json.getBoolean("signature"),
    aloud = json.getBoolean("aloud"),
    due = json.getJSONArray("due").strings(),
    wantsCompany = json.getBoolean("wants_company"),
    save = json.getBoolean("save"),
)

/** Rust writes "hide" for a plain deed and {"open_app": 3} for one with a value. */
private fun readDeed(json: Any): Deed = when {
    json == "hide" -> Deed.Hide
    json is JSONObject && json.has("touch") -> Deed.Use(readTouch(json.getJSONObject("touch")))
    json is JSONObject && json.has("music") -> Deed.Play(Music.valueOf(json.getString("music").uppercase()))
    json is JSONObject && json.has("launch") -> Deed.Open(readLaunch(json.getJSONObject("launch")))
    json is JSONObject && json.has("weather") -> Deed.Weather(json.getString("weather"))
    json is JSONObject && json.has("session") -> Deed.Session(json.getBoolean("session"))
    json is JSONObject && json.has("inbox") -> Deed.Inbox(json.getJSONObject("inbox").getBoolean("important"))
    json is JSONObject && json.has("reply") -> Deed.Reply(json.getString("reply"))
    json is JSONObject && json.has("call") -> Deed.Call(json.getJSONObject("call").getBoolean("pick_up"))
    json == "brief" -> Deed.Brief
    json == "invite" -> Deed.Invite
    json == "end_route" -> Deed.EndRoute
    json is JSONObject && json.has("do") -> Deed.Do(json.getString("do"))
    json is JSONObject && json.has("agenda") -> Deed.Agenda(json.getJSONObject("agenda").getBoolean("tomorrow"))
    json is JSONObject && json.has("look_at") -> Deed.LookAt(json.getString("look_at"))
    json is JSONObject && json.has("look_up") -> Deed.LookUp(json.getString("look_up"))
    json is JSONObject && json.has("ask") -> Deed.Ask(json.getString("ask"))
    json is JSONObject && json.has("answer") -> Deed.Answer(json.getBoolean("answer"))
    json is JSONObject && json.has("open_app") -> Deed.OpenApp(json.getInt("open_app"))
    json is JSONObject && json.has("close_app") -> Deed.CloseApp(if (json.isNull("close_app")) null else json.getInt("close_app"))
    json is JSONObject && json.has("stop") -> Deed.Stop(json.getJSONObject("stop").getBoolean("done"))
    json is JSONObject && json.has("flashlight") -> Deed.Flashlight(json.getBoolean("flashlight"))
    json is JSONObject && json.has("take_photo") -> Deed.TakePhoto(json.getJSONObject("take_photo").getBoolean("selfie"))
    else -> error("unknown deed: $json")
}

private fun readLaunch(json: JSONObject): Launch {
    fun app() = if (json.isNull("app")) null else json.getInt("app")
    return when (val what = json.getString("what")) {
        "search" -> Launch.Search(json.getString("text"), app())
        "play" -> Launch.Play(json.getString("text"), app())
        "directions" -> Launch.Directions(json.getString("text"), json.text("by")?.let { Vehicle.valueOf(it.uppercase()) }, json.getBoolean("maps"))
        "call" -> Launch.Call(json.getString("text"))
        "settings" -> Launch.Settings(Launch.Page.valueOf(json.getString("page").uppercase()))
        else -> error("unknown launch: $what")
    }
}

private fun readTouch(json: JSONObject): Touch = when (val name = json.getString("do")) {
    "scroll" -> Touch.Scroll(
        Touch.Toward.valueOf(json.getString("toward").uppercase()), Touch.Far.valueOf(json.getString("far").uppercase()),
    )
    "press" -> Touch.Press(Touch.Key.valueOf(json.getString("key").uppercase()))
    "tap" -> Touch.Tap(json.getString("name"))
    "double_tap" -> Touch.DoubleTap(json.getString("name"))
    "hold" -> Touch.Hold(json.getString("name"))
    "zoom" -> Touch.Zoom(json.getBoolean("closer"))
    "edit" -> Touch.Change(Touch.Edit.valueOf(json.getString("how").uppercase()))
    "numbers" -> Touch.Numbers
    "type" -> Touch.Type(json.getString("text"))
    "replace" -> Touch.Replace(json.getString("old"), json.getString("new"))
    "erase" -> Touch.Erase(json.getBoolean("all"))
    "enter" -> Touch.Enter
    "send" -> Touch.Send
    "open_chat" -> Touch.OpenChat(json.getString("person"))
    "send_photo" -> Touch.SendPhoto(json.getString("person"))
    "read_last" -> Touch.ReadLast
    "read_screen" -> Touch.ReadScreen
    "name_app" -> Touch.NameApp
    else -> error("unknown touch: $name")
}

private fun readStatus(json: JSONObject) = Status(
    feeling = json.getString("feeling"),
    doing = json.getString("doing"),
    season = json.getString("season"),
    energy = json.getDouble("energy").toFloat(),
    joy = json.getDouble("joy").toFloat(),
    today = json.getString("today"),
    slot = json.getInt("slot"),
    pets = json.getInt("pets"),
    naps = json.getInt("naps"),
    glasses = json.getInt("glasses"),
    entries = json.getJSONArray("entries").strings(),
    lessons = json.getJSONArray("lessons").strings(),
    facts = json.getJSONArray("facts").strings(),
    notes = json.getJSONArray("notes").strings(),
    sleeping = json.getBoolean("sleeping"),
    pomodoro = json.text("pomodoro"),
    isFocusing = json.getBoolean("focusing"),
    stopwatch = json.getBoolean("stopwatch"),
    ringing = json.text("ringing"),
    dueMillis = if (json.isNull("due")) null else json.getLong("due") * 1000,
    dueIsAlarm = json.getBoolean("due_alarm"),
)
