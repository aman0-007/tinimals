package app.deskpet.device

import android.content.Context
import android.database.ContentObserver
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import kotlin.math.sqrt

/** Feels when the phone is shaken, and sees when its screen becomes as bright as it gets. */
class PhoneSense(private val context: Context, private val onShake: () -> Unit, private val onGlare: () -> Unit) {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val shakes = Shakes()
    private var isOn = false
    private var brightness = 0

    private val motion = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val (x, y, z) = event.values
            if (shakes.feel(sqrt(x * x + y * y + z * z), event.timestamp / 1_000_000)) onShake()
        }

        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
    }

    private val light = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            val before = brightness
            brightness = readBrightness()
            if (brightness >= GLARE && before < GLARE) onGlare()
        }
    }

    fun set(on: Boolean) {
        if (on == isOn) return
        isOn = on
        if (!on) {
            sensors.unregisterListener(motion)
            return context.contentResolver.unregisterContentObserver(light)
        }
        // A phone without this sensor is simply never shaken.
        sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sensors.registerListener(motion, it, SensorManager.SENSOR_DELAY_UI) }
        brightness = readBrightness()
        context.contentResolver.registerContentObserver(Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS), false, light)
    }

    private fun readBrightness() = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 0)

    private companion object {
        /** Of 255. */
        const val GLARE = 250
    }
}

/** Tells shaking from a single bump. */
class Shakes {
    private val jolts = ArrayDeque<Long>()
    private var quietUntil = Long.MIN_VALUE

    /** [force] in m/s², gravity included. Returns true once for each time the phone is shaken. */
    fun feel(force: Float, millis: Long): Boolean {
        if (force < JOLT || millis < quietUntil || jolts.lastOrNull()?.let { millis - it < APART_MILLIS } == true) return false
        jolts += millis
        while (millis - jolts.first() > WITHIN_MILLIS) jolts.removeFirst()
        if (jolts.size < ENOUGH) return false
        jolts.clear()
        quietUntil = millis + REST_MILLIS
        return true
    }

    private companion object {
        const val JOLT = 21f
        const val ENOUGH = 4
        const val APART_MILLIS = 80L
        const val WITHIN_MILLIS = 1_200L
        const val REST_MILLIS = 2_500L
    }
}
