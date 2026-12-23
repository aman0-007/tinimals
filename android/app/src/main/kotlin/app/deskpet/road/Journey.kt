package app.deskpet.road

import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import org.json.JSONObject

data class Point(val latitude: Double, val longitude: Double)

/** Something to do [at] so many metres from the start. */
data class Turn(val at: Double, val words: String)

/** A way from here to there, and how far along it the user is. */
class Journey(private val points: List<Point>, private val turns: List<Turn>, private val seconds: Double) {
    /** Metres from the start to each of the [points]. */
    private val marks = points.zipWithNext { a, b -> a.distanceTo(b) }.runningFold(0.0, Double::plus)
    private var along = 0.0
    private var furthest = 0.0

    val length get() = marks.last()

    /** What to do next, how far away that is, and what is left of the way. */
    val lines: List<String>
        get() {
            val index = turns.indexOfFirst { it.at > along + PASSED }.let { if (it < 0) turns.lastIndex else it }
            val turn = turns[index]
            val after = turns.getOrNull(index + 1)?.takeIf { it.at - turn.at < RIGHT_AFTER && index + 1 < turns.lastIndex }
            val words = if (after == null) turn.words else "${turn.words}, then ${after.words.replaceFirstChar(Char::lowercase)}"
            return listOf(distance(turn.at - along), words, summary())
        }

    val isOver get() = length - along < ARRIVED

    /** "25 min · 12 km" */
    fun summary(): String {
        val left = (length - along).coerceAtLeast(0.0)
        val minutes = (seconds * left / length.coerceAtLeast(1.0) / 60).roundToInt().coerceAtLeast(1)
        return "${if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min"} · ${distance(left)}"
    }

    /** The user is at [here] now, give or take [accuracy] metres. Returns false if that is not on the way. */
    fun follow(here: Point, accuracy: Double): Boolean {
        val reach = OFF_THE_WAY + accuracy.coerceAtMost(OFF_THE_WAY)
        // The way may cross itself or come back on the other side, so rather go on from where they were.
        val (off, place) = nearest(here, along - LOOK_BACK, along + LOOK_AHEAD).takeIf { it.first <= reach } ?: nearest(here, 0.0, length)
        if (off > reach) return false
        along = place
        // After a detour they may be further back than before, but nobody drives back for long.
        if (place < furthest - WRONG_WAY - accuracy) return false
        furthest = maxOf(furthest, place)
        return true
    }

    /** How far off the way [here] is between [from] and [to], and where the way is closest. */
    private fun nearest(here: Point, from: Double, to: Double): Pair<Double, Double> {
        var best = Double.MAX_VALUE to along
        for (i in 0 until points.lastIndex) {
            if (marks[i + 1] < from || marks[i] > to) continue
            val (x, y) = here.from(points[i])
            val (dx, dy) = points[i + 1].from(points[i])
            val square = dx * dx + dy * dy
            val part = if (square == 0.0) 0.0 else ((x * dx + y * dy) / square).coerceIn(0.0, 1.0)
            val off = hypot(x - part * dx, y - part * dy)
            if (off < best.first) best = off to marks[i] + part * (marks[i + 1] - marks[i])
        }
        return best
    }

    companion object {
        private const val PASSED = 6.0
        private const val RIGHT_AFTER = 60.0
        private const val ARRIVED = 25.0
        private const val OFF_THE_WAY = 40.0
        private const val WRONG_WAY = 80.0
        private const val LOOK_BACK = 100.0
        private const val LOOK_AHEAD = 400.0

        /** Not worth a word: the road goes on, or they are part of what came before. */
        private val SILENT = setOf("depart", "new name", "notification", "exit roundabout", "exit rotary")

        /** Reads the answer of an OSRM server for the way to [destination]. */
        fun read(json: JSONObject, destination: String): Journey {
            val route = json.getJSONArray("routes").getJSONObject(0)
            val steps = route.getJSONArray("legs").getJSONObject(0).getJSONArray("steps").let { all -> List(all.length(), all::getJSONObject) }
            val points = mutableListOf<Point>()
            val turns = mutableListOf<Turn>()
            var metres = 0.0
            for (step in steps) {
                words(step, destination)?.let { turns += Turn(metres, it) }
                val line = step.getJSONObject("geometry").getJSONArray("coordinates")
                for (i in 0 until line.length()) {
                    val point = line.getJSONArray(i).run { Point(getDouble(1), getDouble(0)) }
                    if (point == points.lastOrNull()) continue
                    points.lastOrNull()?.let { metres += it.distanceTo(point) }
                    points += point
                }
            }
            if (points.isEmpty() || turns.isEmpty()) throw org.json.JSONException("No way")
            return Journey(points, turns, route.getDouble("duration"))
        }

        /** What to do at a [step], or null if there is nothing to do. */
        private fun words(step: JSONObject, destination: String): String? {
            val maneuver = step.getJSONObject("maneuver")
            val type = maneuver.getString("type")
            val side = maneuver.optString("modifier")
            if (type == "arrive") return "Arrive at $destination"
            if (type in SILENT || side == "straight" && type in setOf("turn", "continue", "merge")) return null
            val road = step.optString("name").ifEmpty { step.optString("ref") }
            val onto = if (road.isEmpty()) "" else " onto $road"
            val hand = side.substringAfterLast(' ')
            return when (type) {
                "roundabout", "rotary" -> if (!maneuver.has("exit")) "Enter the roundabout"
                    else "At the roundabout, take the ${maneuver.getInt("exit").let { "$it${ending(it)}" }} exit"
                "roundabout turn" -> "At the small roundabout, turn $hand"
                "fork" -> if (hand == "straight") "Go straight" else "Keep $hand"
                "merge" -> "Merge $hand"
                "on ramp", "off ramp" -> if (hand == "straight") "Take the ramp" else "Take the ramp on the $hand"
                else -> when (side) {
                    "uturn" -> "Make a U-turn"
                    "slight left", "slight right" -> "Turn slightly $hand"
                    "sharp left", "sharp right" -> "Turn sharp $hand"
                    "straight" -> "Go straight"
                    else -> "Turn $hand"
                }
            } + onto
        }

        private fun ending(number: Int) = when {
            number % 100 in 11..13 -> "th"
            else -> listOf("th", "st", "nd", "rd").getOrElse(number % 10) { "th" }
        }

        /** Exact only where that matters. */
        fun distance(metres: Double): String = when {
            metres < 95 -> "${(metres / 10).roundToInt().coerceAtLeast(1) * 10} m"
            metres < 975 -> "${(metres / 50).roundToInt() * 50} m"
            metres < 9950 -> "%.1f km".format(Locale.ROOT, metres / 1000).replace(".0 ", " ")
            else -> "${(metres / 1000).roundToInt()} km"
        }
    }
}

private const val METRES_PER_DEGREE = 111_195.0

/** Metres to the east and north of [other]; good enough for a few hundred kilometres. */
internal fun Point.from(other: Point): Pair<Double, Double> {
    val east = (longitude - other.longitude) * cos(Math.toRadians((latitude + other.latitude) / 2))
    return east * METRES_PER_DEGREE to (latitude - other.latitude) * METRES_PER_DEGREE
}

internal fun Point.distanceTo(other: Point): Double = from(other).let { (x, y) -> hypot(abs(x), abs(y)) }
