package app.deskpet.core

import org.json.JSONArray
import org.json.JSONObject
import java.util.TimeZone

/** Where to draw which sprite, and when to look again. Reused for every step. */
class Picture {
    internal val raw = FloatArray(5)
    val left get() = raw[0]
    val top get() = raw[1]
    val sprite get() = raw[2].toInt()
    val flipped get() = raw[3] != 0f
    val waitMillis get() = raw[4].toLong()
}

/** What the bubble shows. A ticker is a running clock that touches pass through. */
data class Speech(val text: String, val isTicker: Boolean)

data class Ring(val text: String, val isAlarm: Boolean)

data class News(val speech: Speech?, val ring: Ring?, val unseen: List<String>, val save: Boolean)

data class Status(
    val feeling: String,
    val routine: String,
    val energy: Float,
    val joy: Float,
    /** One letter per half hour, see Activity in the Rust core. */
    val today: String,
    val usual: String,
    val slot: Int,
    val pets: Int,
    val naps: Int,
    val entries: List<String>,
    val sleeping: Boolean,
    val pomodoro: String?,
    val stopwatch: Boolean,
    val ringing: String?,
    val dueMillis: Long?,
    val dueIsAlarm: Boolean,
)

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

    fun grab(x: Float, y: Float) = grab(handle, x, y)
    fun drag(x: Float, y: Float) = drag(handle, x, y)
    fun release(vx: Float, vy: Float) = run("release", "vx" to vx, "vy" to vy)

    fun setScreen(area: Area, scale: Int) =
        run("screen", "x" to area.left, "y" to area.top, "w" to area.width, "h" to area.height, "scale" to scale)

    fun setOptions(paused: Boolean, stay: Boolean) = run("options", "paused" to paused, "stay" to stay)
    fun setBattery(percent: Int, charging: Boolean) = run("battery", "percent" to percent, "charging" to charging)
    fun hold(on: Boolean) = run("hold", "on" to on)
    fun poke() = run("poke")
    fun peek() = run("peek")
    fun toggleSleep() = run("toggle_sleep")

    fun preview(text: String) = answer("preview", "text" to text)
    fun add(text: String) = answer("add", "text" to text)
    fun startTimer(minutes: Int) = answer("timer", "minutes" to minutes)
    fun remove(index: Int) = run("remove", "index" to index)
    fun togglePomodoro() = run("toggle_pomodoro")
    fun toggleStopwatch() = run("toggle_stopwatch")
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

    private companion object {
        init {
            System.loadLibrary("deskpet")
        }

        @JvmStatic
        private external fun create(
            manifest: String, sheet: ByteArray, memory: String, seed: Long, millis: Long, offset: Long,
        ): Long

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
    val right get() = left + width
    val bottom get() = top + height
}

private fun JSONObject.text(name: String): String? = if (isNull(name)) null else getString(name)

private fun JSONArray.strings(): List<String> = List(length(), ::getString)

private fun readNews(json: JSONObject) = News(
    speech = json.optJSONObject("speech")?.let { Speech(it.getString("text"), it.getString("kind") == "ticker") },
    ring = json.optJSONObject("ring")?.let { Ring(it.getString("text"), it.getBoolean("alarm")) },
    unseen = json.getJSONArray("unseen").strings(),
    save = json.getBoolean("save"),
)

private fun readStatus(json: JSONObject) = Status(
    feeling = json.getString("feeling"),
    routine = json.getString("routine"),
    energy = json.getDouble("energy").toFloat(),
    joy = json.getDouble("joy").toFloat(),
    today = json.getString("today"),
    usual = json.getString("usual"),
    slot = json.getInt("slot"),
    pets = json.getInt("pets"),
    naps = json.getInt("naps"),
    entries = json.getJSONArray("entries").strings(),
    sleeping = json.getBoolean("sleeping"),
    pomodoro = json.text("pomodoro"),
    stopwatch = json.getBoolean("stopwatch"),
    ringing = json.text("ringing"),
    dueMillis = if (json.isNull("due")) null else json.getLong("due") * 1000,
    dueIsAlarm = json.getBoolean("due_alarm"),
)
