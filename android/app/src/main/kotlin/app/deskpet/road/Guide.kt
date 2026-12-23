package app.deskpet.road

import android.util.Log
import androidx.annotation.StringRes
import app.deskpet.R
import app.deskpet.core.Vehicle
import app.deskpet.device.Place
import java.io.IOException
import java.util.concurrent.Executor

/** Where the phone is, give or take [accuracy] metres. [heading] is null while it does not move. */
class Fix(val point: Point, val accuracy: Double, val heading: Float?, val millis: Long)

/**
 * Leads the way: waits for the first [Fix], finds the place and the route to
 * it, follows the user, and looks for a new way if they leave it. Main thread only.
 */
class Guide(
    private val events: Events, private val worker: Executor, private val post: (() -> Unit) -> Unit, private val atlas: Atlas = Atlas(),
) {
    interface Events {
        /** What to do next, or nothing while it looks for that. */
        fun onWay(lines: List<String>)
        fun onFound(place: String, summary: String)
        fun onNewWay()
        fun onTrouble(@StringRes reason: Int, place: String)

        /** It is over, for any reason. */
        fun onEnd()
    }

    private class Trip(val name: String, val vehicle: Vehicle) {
        var place: Place? = null
        var journey: Journey? = null
        var isAsking = false
        /** Times that the phone was not on the way in a row. */
        var strays = 0
        var askAgain = 0L
        var isQuietUntil = 0L
    }

    private var trip: Trip? = null

    val isOn get() = trip != null

    /** Where it goes to, as the user named it. */
    val destination get() = trip?.let { it.place?.name ?: it.name }

    fun depart(name: String, vehicle: Vehicle) {
        trip = Trip(name, vehicle)
    }

    fun end() {
        if (trip == null) return
        trip = null
        events.onEnd()
    }

    /** The user does not let it know where the phone is, or it is switched off. */
    fun fail(@StringRes reason: Int) {
        val name = destination ?: return
        events.onTrouble(reason, name)
        end()
    }

    fun onFix(fix: Fix) {
        val trip = trip ?: return
        val journey = trip.journey
        if (journey == null) {
            // The first one is often far off. A good one follows soon.
            if (fix.accuracy <= GOOD_ENOUGH) ask(trip, fix)
            return
        }
        if (fix.accuracy > USABLE) return
        if (!journey.follow(fix.point, fix.accuracy)) {
            if (++trip.strays >= STRAYS) ask(trip, fix)
            return
        }
        trip.strays = 0
        if (fix.millis < trip.isQuietUntil) return
        events.onWay(journey.lines)
        if (journey.isOver) end()
    }

    private fun ask(trip: Trip, fix: Fix) {
        if (trip.isAsking || fix.millis < trip.askAgain) return
        trip.isAsking = true
        worker.execute {
            val answer = runCatching {
                val place = trip.place ?: atlas.find(trip.name, fix.point)
                place?.let { it to atlas.route(fix.point, it, trip.vehicle, fix.heading) }
            }
            post {
                trip.isAsking = false
                trip.askAgain = fix.millis + PAUSE_MILLIS
                if (trip === this.trip) use(trip, answer, fix)
            }
        }
    }

    private fun use(trip: Trip, answer: Result<Pair<Place, Journey>?>, fix: Fix) {
        val isFirst = trip.journey == null
        val trouble = answer.exceptionOrNull()
        if (trouble != null) {
            if (trouble !is IOException) throw trouble
            Log.w("Deskpet", "No way", trouble)
            // On the road, the next try may work.
            if (isFirst) fail(R.string.road_no_way)
            return
        }
        val (place, journey) = answer.getOrNull() ?: return fail(R.string.road_no_place)
        trip.place = place
        trip.journey = journey
        trip.strays = 0
        if (isFirst) {
            trip.isQuietUntil = fix.millis + INTRODUCTION_MILLIS
            events.onFound(place.name, journey.summary())
        } else {
            events.onNewWay()
        }
    }

    private companion object {
        /** In metres. */
        const val GOOD_ENOUGH = 60.0
        const val USABLE = 100.0
        const val STRAYS = 4
        const val PAUSE_MILLIS = 8_000L
        const val INTRODUCTION_MILLIS = 6_000L
    }
}
