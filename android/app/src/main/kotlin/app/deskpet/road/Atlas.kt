package app.deskpet.road

import android.util.Log
import app.deskpet.core.Vehicle
import app.deskpet.device.Place
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Finds places and the way to them on the map of OpenStreetMap, with free
 * servers that need no key. They are told what is looked for, about where the
 * user is, and for the way itself exactly where. Every call waits for the
 * internet, so it belongs on a background thread, and fails with an [IOException].
 */
class Atlas(private val read: (String) -> String = ::patiently) {
    /** The place called [name], rather one close to [near]. Null if there is none. */
    fun find(name: String, near: Point): Place? {
        val kind = kindOf(name)
        if (kind != null) {
            // Of a kind, the closest one is the right one.
            val any = AROUND.firstNotNullOfOrNull { around -> search("[$kind]", near, around, isBounded = true).ifEmpty { null } }
            return any?.minBy { it.at.distanceTo(near) }?.place(plain(name).replaceFirstChar(Char::uppercase))
        }
        val found = search(name, near, AROUND.last(), isBounded = false)
        val first = found.firstOrNull() ?: return null
        // The Taj Mahal is not its little copy in the next park, but a temple is rather the one close by.
        val alike = found.filter { it.name.equals(first.name, ignoreCase = true) }
        val famous = alike.filter { it.fame >= FAMOUS }.maxByOrNull { it.fame }
        return (famous ?: alike.minBy { it.at.distanceTo(near) }).place(name)
    }

    private class Found(val name: String, val town: String, val at: Point, val fame: Double) {
        fun place(otherwise: String) = Place(listOf(name.ifEmpty { otherwise }, town).filter { it.isNotEmpty() }.distinct().joinToString(", "), at.latitude, at.longitude)
    }

    /** [around] is in degrees to each side. */
    private fun search(words: String, near: Point, around: Double, isBounded: Boolean): List<Found> {
        val box = "%.3f,%.3f,%.3f,%.3f".format(Locale.ROOT, near.longitude - around, near.latitude + around, near.longitude + around, near.latitude - around)
        val url = "$PLACES?q=${URLEncoder.encode(words.trim(), "UTF-8")}&viewbox=$box&bounded=${if (isBounded) 1 else 0}&limit=$MOST&addressdetails=1&accept-language=en&format=json"
        return ask(url, { JSONArray(it) }) { all ->
            List(all.length(), all::getJSONObject).filter { it.optString("type") != "construction" }.map {
                val address = it.optJSONObject("address")
                val town = listOf("city", "town", "village", "state_district", "state").firstNotNullOfOrNull { key -> address?.optString(key)?.ifEmpty { null } }
                Found(it.optString("name"), town.orEmpty(), Point(it.getDouble("lat"), it.getDouble("lon")), it.optDouble("importance", 0.0))
            }
        }
    }

    /** The way there. [heading] is where the user moves to, in degrees, if they do: nobody should turn round in the middle of the road. */
    fun route(from: Point, to: Place, vehicle: Vehicle, heading: Float? = null): Journey {
        val profile = when (vehicle) {
            Vehicle.FOOT -> "foot"
            Vehicle.BICYCLE -> "bike"
            Vehicle.MOTORCYCLE, Vehicle.CAR -> "car"
        }
        val ends = "%.6f,%.6f;%.6f,%.6f".format(Locale.ROOT, from.longitude, from.latitude, to.longitude, to.latitude)
        val url = "$ROUTES/routed-$profile/route/v1/driving/$ends?steps=true&overview=false&geometries=geojson"
        val read = { json: JSONObject -> Journey.read(json, to.name) }
        if (heading != null) runCatching { ask("$url&bearings=${heading.toInt().mod(360)},60;", ::JSONObject, read) }.onSuccess { return it }
        return ask(url, ::JSONObject, read)
    }

    private fun <J, T> ask(url: String, parse: (String) -> J, take: (J) -> T): T = try {
        take(parse(read(url)))
    } catch (e: JSONException) {
        throw IOException("Not what was expected", e)
    }

    companion object {
        private const val PLACES = "https://nominatim.openstreetmap.org/search"
        private const val ROUTES = "https://routing.openstreetmap.de"
        /** In degrees; one is about 100 km. */
        private val AROUND = listOf(0.03, 0.25)
        private const val MOST = 40

        /** As the map rates it, from 0 to 1. */
        private const val FAMOUS = 0.4
        private const val PATIENCE = 15_000
        private const val AGAIN_MILLIS = 2_000L

        /** What people look for by kind rather than by name, as the map calls it. */
        private val KINDS = mapOf(
            "amenity=fuel" to "petrol pump|petrol pumps|petrol station|gas station|fuel station|fuel pump|cng pump",
            "amenity=atm" to "atm|cash machine",
            "amenity=hospital" to "hospital",
            "amenity=pharmacy" to "pharmacy|chemist|medical store|medical shop",
            "amenity=police" to "police station|police",
            "amenity=bank" to "bank",
            "amenity=restaurant" to "restaurant",
            "amenity=cafe" to "cafe|coffee shop",
            "amenity=toilets" to "toilet|toilets|washroom|public toilet",
            "amenity=parking" to "parking|car park",
            "amenity=school" to "school",
            "railway=station" to "railway station|train station|metro station|station",
            "highway=bus_stop" to "bus stop",
            "leisure=park" to "park",
            "shop=supermarket" to "supermarket|grocery store",
        ).flatMap { (kind, names) -> names.split('|').map { it to kind } }.toMap()

        private val LITTLE = Regex("^(the|a|an|any|some)\\s+|^(nearest|closest|nearby)\\s+|\\s+(near me|nearby|near by|around here|close by)$")

        /** "the nearest petrol pump" to amenity=fuel. */
        fun kindOf(name: String): String? = KINDS[plain(name)]

        private fun plain(name: String) = generateSequence(name.lowercase().trim()) { it.replace(LITTLE, "") }.zipWithNext().first { (a, b) -> a == b }.first

        /** Free servers stumble now and then, and so does the internet on the road. */
        private fun patiently(url: String): String = try {
            download(url)
        } catch (e: IOException) {
            Log.i("Deskpet", "Once more", e)
            Thread.sleep(AGAIN_MILLIS)
            download(url)
        }

        private fun download(url: String): String {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = PATIENCE
            connection.readTimeout = PATIENCE
            // The servers want to know which app asks.
            connection.setRequestProperty("User-Agent", "Tinimals (Android)")
            try {
                return connection.inputStream.bufferedReader().use { it.readText() }
            } finally {
                connection.disconnect()
            }
        }
    }
}
