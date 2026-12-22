package app.deskpet.pet

import android.app.KeyguardManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings.canDrawOverlays
import android.view.Display
import android.view.WindowManager
import app.deskpet.alarm.Notifications
import app.deskpet.brain

/** Decides when the pet is on the screen, and tells it about the battery. */
class PetService : Service() {
    private lateinit var overlay: PetOverlay
    private val update = { updateVisibility() }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_BATTERY_CHANGED) onBattery(intent) else updateVisibility()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForeground(Notifications.PET_ID, Notifications(this).pet())
        val display = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val windows = createDisplayContext(display)
            .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        overlay = PetOverlay(windows, brain)
        val events = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        registerReceiver(receiver, events)
        brain.addListener(update)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        updateVisibility()
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateVisibility()
    }

    override fun onDestroy() {
        brain.removeListener(update)
        unregisterReceiver(receiver)
        overlay.hide()
        super.onDestroy()
    }

    private fun updateVisibility() {
        if (!brain.settings.enabled || !canDrawOverlays(this)) {
            overlay.hide()
            stopSelf()
        } else if (isScreenInUse() && !isHiddenByRotation()) {
            overlay.show()
        } else {
            overlay.hide()
        }
    }

    private fun isScreenInUse() = getSystemService(PowerManager::class.java).isInteractive &&
        !getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun isHiddenByRotation() = brain.settings.hideInLandscape &&
        resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun onBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val full = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 0)
        if (level < 0 || full <= 0) return
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        brain.setBattery((level * 100 / full).coerceIn(0, 100), plugged)
    }

    companion object {
        /** Starts the pet if it is switched on and allowed to appear. */
        fun sync(context: Context) {
            if (context.brain.settings.enabled && canDrawOverlays(context)) {
                context.startForegroundService(Intent(context, PetService::class.java))
            }
        }
    }
}
