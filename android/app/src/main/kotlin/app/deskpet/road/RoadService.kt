package app.deskpet.road

import android.annotation.SuppressLint
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.os.IBinder
import android.util.Log
import app.deskpet.R
import app.deskpet.alarm.Notifications
import app.deskpet.brain

/** Knows where the phone is, only while the pet leads the way. */
class RoadService : Service(), LocationListener {
    private val locations by lazy { getSystemService(LocationManager::class.java) }
    private val update = { if (!brain.guide.isOn) stopSelf() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        brain.addListener(update)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val isAllowed = try {
            startForeground(Notifications.ROAD_ID, Notifications(this, brain.settings).road(brain.guide.destination.orEmpty()), FOREGROUND_SERVICE_TYPE_LOCATION)
            true
        } catch (e: SecurityException) {
            Log.w("Deskpet", "May not know where the phone is", e)
            false
        }
        when {
            !isAllowed -> brain.guide.fail(R.string.road_needs_place)
            !locations.isLocationEnabled -> brain.guide.fail(R.string.road_location_off)
            else -> look()
        }
        update()
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission") // The page that starts this has it, and Android ends the app if it is taken away.
    private fun look() {
        val provider = listOf(LocationManager.FUSED_PROVIDER, LocationManager.GPS_PROVIDER).firstOrNull(locations::hasProvider)
            ?: return brain.guide.fail(R.string.road_location_off)
        val often = LocationRequest.Builder(EVERY_MILLIS).setQuality(LocationRequest.QUALITY_HIGH_ACCURACY).build()
        locations.requestLocationUpdates(provider, often, mainExecutor, this)
    }

    override fun onLocationChanged(location: Location) {
        val heading = location.bearing.takeIf { location.hasBearing() && location.speed > MOVING }
        val accuracy = if (location.hasAccuracy()) location.accuracy.toDouble() else 0.0
        brain.guide.onFix(Fix(Point(location.latitude, location.longitude), accuracy, heading, location.elapsedRealtimeMillis))
    }

    override fun onProviderDisabled(provider: String) = brain.guide.fail(R.string.road_location_off)

    override fun onDestroy() {
        brain.removeListener(update)
        locations.removeUpdates(this)
        // Android may also end it by itself.
        brain.guide.end()
        super.onDestroy()
    }

    private companion object {
        const val EVERY_MILLIS = 1_000L

        /** In metres per second. */
        const val MOVING = 2f
    }
}
