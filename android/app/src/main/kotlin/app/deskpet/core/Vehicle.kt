package app.deskpet.core

import androidx.annotation.StringRes
import app.deskpet.R

/** What the user travels by, and the pet along with them. [mode] is how Google Maps calls it. */
enum class Vehicle(@param:StringRes val label: Int, val mode: String) {
    FOOT(R.string.by_foot, "w"),
    BICYCLE(R.string.by_bicycle, "b"),
    MOTORCYCLE(R.string.by_motorcycle, "l"),
    CAR(R.string.by_car, "d");

    fun next() = entries[(ordinal + 1) % entries.size]
}
