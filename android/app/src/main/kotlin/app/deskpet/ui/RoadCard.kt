package app.deskpet.ui

import android.content.Context
import android.widget.LinearLayout
import app.deskpet.R
import app.deskpet.core.Settings

/** How the pet comes along on the road. */
fun Context.roadCard(settings: Settings): LinearLayout = card(R.string.road) {
    addView(text(getString(R.string.road_help), 13f, R.color.muted))
    addView(toggle(R.string.road_leads, settings.leads) { settings.leads = it })
    addView(toggle(R.string.road_along, settings.ridesAlong) { settings.ridesAlong = it })
    addView(row(getString(R.string.road_by), nextLink({ getString(settings.vehicle.label) }) { settings.vehicle = settings.vehicle.next() }))
    addView(toggle(R.string.road_aloud, settings.saysTurns) { settings.saysTurns = it })
    addView(text(getString(R.string.road_safe), 13f, R.color.muted))
    addView(text(getString(R.string.road_privacy), 13f, R.color.muted))
}

/** The pet's house, its friends, and the water they drink. */
fun Context.lifeCard(settings: Settings): LinearLayout = card(R.string.life) {
    addView(row(getString(R.string.home), nextLink({ getString(settings.home.label) }) { settings.home = settings.home.next() }))
    addView(toggle(R.string.home_always, settings.homeAlways) { settings.homeAlways = it })
    addView(toggle(R.string.guests, settings.guests) { settings.guests = it })
    addView(toggle(R.string.senses, settings.senses) { settings.senses = it })
    val water = { if (settings.waterMinutes == 0) getString(R.string.off) else resources.getQuantityString(R.plurals.every_hours, settings.waterMinutes / 60, settings.waterMinutes / 60) }
    addView(row(getString(R.string.water), nextLink(water) { settings.waterMinutes = (settings.waterMinutes / 60 + 1) % (MOST_HOURS + 1) * 60 }))
    addView(text(getString(R.string.life_help), 13f, R.color.muted))
}

private const val MOST_HOURS = 3

/** Shows [label], and what it is after each tap. */
private fun Context.nextLink(label: () -> String, onTap: () -> Unit) = link(label()) {}.apply {
    setOnClickListener {
        onTap()
        text = label()
    }
}
