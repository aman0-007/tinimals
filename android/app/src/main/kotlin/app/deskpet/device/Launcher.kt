package app.deskpet.device

import android.Manifest.permission.READ_CONTACTS
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.MediaStore
import android.provider.Settings
import androidx.annotation.StringRes
import app.deskpet.R
import app.deskpet.core.Launch
import app.deskpet.core.Vehicle
import app.deskpet.hands.Hands

/** Opens other apps with something to look up, play or call. */
class Launcher(private val context: Context) {
    /** [app] is the package that was asked for, if any. Returns what went wrong, or null. */
    @StringRes
    fun open(launch: Launch, app: String?): Int? = when (launch) {
        is Launch.Search -> search(launch.text, app)
        is Launch.Play -> play(launch.text, app)
        is Launch.Directions -> lead(launch.text, launch.by ?: Vehicle.CAR)
        is Launch.Call -> call(launch.text)
        is Launch.Settings -> start(Intent(pageOf(launch.page)))
    }

    /** Has Google Maps lead the way, or shows the place in any other map. */
    @StringRes
    fun lead(place: String, by: Vehicle): Int? =
        start(view("google.navigation:q=${Uri.encode(place)}&mode=${by.mode}")) ?.let { start(view("geo:0,0?q=${Uri.encode(place)}")) }

    /** Whether [app] takes a search from others. */
    fun canSearch(app: String) = context.packageManager.resolveActivity(Intent(Intent.ACTION_SEARCH).setPackage(app), 0) != null

    private fun search(text: String, app: String?): Int? {
        val inside = Intent(Intent.ACTION_SEARCH).setPackage(app).putExtra(SearchManager.QUERY, text)
        if (app != null && start(inside) == null) return null
        return start(view("https://www.google.com/search?q=${Uri.encode(text)}"))
    }

    private fun play(text: String, app: String?): Int? {
        val music = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).setPackage(app)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*").putExtra(SearchManager.QUERY, text)
        val inside = Intent(Intent.ACTION_SEARCH).setPackage(app).putExtra(SearchManager.QUERY, text)
        if (start(music) == null || app != null && start(inside) == null) return null
        return start(view("https://www.youtube.com/results?search_query=${Uri.encode(text)}"))
    }

    /** Shows the number, so that nobody is called by mistake. */
    private fun call(name: String): Int? {
        if (name.count(Char::isDigit) >= SHORTEST_NUMBER) return dial(name.filter { it.isDigit() || it == '+' })
        if (context.checkSelfPermission(READ_CONTACTS) != PERMISSION_GRANTED) return R.string.need_contacts
        val people = people()
        val found = Hands.choose(name, people.map { it.first })
        val names = found.map { people[it].first }.distinct()
        return when (names.size) {
            0 -> R.string.no_contact
            1 -> dial(people[found.first()].second)
            else -> R.string.which_contact
        }
    }

    private fun dial(number: String) = start(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))

    private fun people(): List<Pair<String, String>> {
        val columns = arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER)
        val people = mutableListOf<Pair<String, String>>()
        context.contentResolver.query(Phone.CONTENT_URI, columns, null, null, "${Phone.IS_SUPER_PRIMARY} DESC")?.use {
            while (it.moveToNext()) people += (it.getString(0) ?: continue) to (it.getString(1) ?: continue)
        }
        return people
    }

    private fun view(link: String) = Intent(Intent.ACTION_VIEW, Uri.parse(link))

    private fun pageOf(page: Launch.Page) = when (page) {
        Launch.Page.WIFI -> Settings.Panel.ACTION_WIFI
        Launch.Page.MOBILE_DATA -> Settings.Panel.ACTION_INTERNET_CONNECTIVITY
        Launch.Page.SOUND -> Settings.ACTION_SOUND_SETTINGS
        Launch.Page.BLUETOOTH -> Settings.ACTION_BLUETOOTH_SETTINGS
        Launch.Page.HOTSPOT -> Settings.ACTION_WIRELESS_SETTINGS
        Launch.Page.BATTERY -> Intent.ACTION_POWER_USAGE_SUMMARY
        Launch.Page.DISPLAY -> Settings.ACTION_DISPLAY_SETTINGS
        Launch.Page.LOCATION -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
        Launch.Page.AIRPLANE -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
    }

    private fun start(intent: Intent): Int? = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        null
    } catch (_: ActivityNotFoundException) {
        R.string.cannot_open
    } catch (_: SecurityException) {
        // The app keeps that page to itself.
        R.string.cannot_open
    }

    private companion object {
        const val SHORTEST_NUMBER = 3
    }
}
