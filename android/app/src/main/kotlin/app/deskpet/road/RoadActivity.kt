package app.deskpet.road

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.content.Context
import android.content.Intent
import app.deskpet.R
import app.deskpet.brain
import app.deskpet.core.Vehicle
import app.deskpet.ui.HelperActivity

/** Sets off. Android lets a service know where the phone is only if a page started it. */
class RoadActivity : HelperActivity(ACCESS_FINE_LOCATION, R.string.road_needs_place, ACCESS_COARSE_LOCATION) {
    override fun begin() {
        intent.getStringExtra(PLACE)?.let { brain.depart(it, Vehicle.valueOf(intent.getStringExtra(VEHICLE)!!)) }
        startForegroundService(Intent(this, RoadService::class.java))
        finish()
    }

    companion object {
        private const val PLACE = "place"
        private const val VEHICLE = "vehicle"

        fun open(context: Context, place: String, vehicle: Vehicle) = context.startActivity(
            Intent(context, RoadActivity::class.java).putExtra(PLACE, place).putExtra(VEHICLE, vehicle.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
