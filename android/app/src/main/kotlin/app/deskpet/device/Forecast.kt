package app.deskpet.device

import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/** A town the user named, and roughly where it is. */
data class Place(val name: String, val latitude: Double, val longitude: Double) {
    override fun toString() = "$latitude,$longitude,$name"

    companion object {
        fun parse(text: String): Place? {
            val parts = text.split(',', limit = 3)
            return if (parts.size < 3) null else Place(parts[2], parts[0].toDoubleOrNull() ?: return null, parts[1].toDoubleOrNull() ?: return null)
        }
    }
}

data class Weather(val code: Int, val isDay: Boolean, val celsius: Double, val wind: Double)

/**
 * The weather from open-meteo.com, which is free for personal use and needs no
 * key. It is told only the town. Every call waits for the internet, so it
 * belongs on a background thread; null means that it did not work.
 */
class Forecast(private val home: String = Locale.getDefault().country, private val read: (String) -> String = ::download) {
    /** The place called [name], if there is one: rather in the user's country, or else the biggest. */
    fun find(name: String): Result<Place?> = ask("$TOWNS?count=10&language=en&format=json&name=${URLEncoder.encode(name.trim(), "UTF-8")}") {
        val all = it.optJSONArray("results")?.let { found -> List(found.length()) { i -> found.getJSONObject(i) } }.orEmpty()
        val exact = all.filter { town -> town.getString("name").equals(name.trim(), ignoreCase = true) }.ifEmpty { all }
        val isHome = { town: JSONObject -> town.optString("country_code") == home }
        val town = exact.firstOrNull { town -> isHome(town) && town.optInt("population") >= TOWN } ?: exact.maxByOrNull { town -> town.optInt("population") }
        town?.run {
            // Whoever hears of a namesake far away should know.
            val country = optString("country").takeIf { !isHome(this) && it.isNotEmpty() && it != getString("name") }
            Place(listOfNotNull(getString("name"), country).joinToString(", "), getDouble("latitude"), getDouble("longitude"))
        }
    }

    fun now(place: Place): Weather? {
        // About a kilometre is exact enough for the weather.
        val at = "latitude=%.2f&longitude=%.2f".format(Locale.ROOT, place.latitude, place.longitude)
        return ask("$WEATHER?$at&current=temperature_2m,weather_code,is_day,wind_speed_10m") {
            val now = it.getJSONObject("current")
            Weather(now.getInt("weather_code"), now.getInt("is_day") == 1, now.getDouble("temperature_2m"), now.getDouble("wind_speed_10m"))
        }.getOrNull()
    }

    private fun <T> ask(url: String, take: (JSONObject) -> T): Result<T> = try {
        Result.success(take(JSONObject(read(url))))
    } catch (e: IOException) {
        Result.failure(e)
    } catch (e: JSONException) {
        Result.failure(e)
    }

    private companion object {
        const val WEATHER = "https://api.open-meteo.com/v1/forecast"
        const val TOWNS = "https://geocoding-api.open-meteo.com/v1/search"
        /** More people than in a village. */
        const val TOWN = 10_000
        const val PATIENCE = 10_000

        fun download(url: String): String {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = PATIENCE
            connection.readTimeout = PATIENCE
            try {
                return connection.inputStream.bufferedReader().use { it.readText() }
            } finally {
                connection.disconnect()
            }
        }
    }
}
