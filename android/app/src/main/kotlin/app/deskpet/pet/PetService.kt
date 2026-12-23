package app.deskpet.pet

import android.Manifest.permission.RECORD_AUDIO
import android.app.Activity
import android.app.KeyguardManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import android.annotation.SuppressLint
import android.provider.Settings.canDrawOverlays
import android.view.Display
import android.view.WindowManager
import app.deskpet.R
import app.deskpet.alarm.Notifications
import app.deskpet.brain
import app.deskpet.device.WifiWatch
import app.deskpet.core.Animal
import app.deskpet.voice.ListenActivity
import app.deskpet.voice.WakeListener

/** Decides when the pet is on the screen, and tells it about the battery. */
class PetService : Service() {
    private lateinit var overlay: PetOverlay
    private val notifications by lazy { Notifications(this, brain.settings) }
    /** The one in the notification. */
    private var animal: Animal? = null
    private val wakeListener by lazy { WakeListener(assets) { ListenActivity.open(this, session = true) } }
    private val update = { updateVisibility() }
    private val wifi by lazy { WifiWatch(this, brain::onWifi) }
    private val audio by lazy { getSystemService(AudioManager::class.java) }

    /** The microphone belongs to the call as long as it lasts. */
    private val onAudioMode = AudioManager.OnModeChangedListener {
        brain.isInCall = it == AudioManager.MODE_IN_CALL || it == AudioManager.MODE_IN_COMMUNICATION
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_BATTERY_CHANGED) onBattery(intent) else updateVisibility()
            if (intent.action == Intent.ACTION_USER_PRESENT && brain.isVisible) brain.greet()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForeground(Notifications.PET_ID, notifications.pet(), FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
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
        audio.addOnModeChangedListener(mainExecutor, onAudioMode)
        onAudioMode.onModeChanged(audio.mode)
        brain.addListener(update)
        wifi.start()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.getBooleanExtra(FROM_PAGE, false) == true) {
            allowHearing()
        } else if (!brain.mayHear && (brain.settings.wakeByName || brain.settings.listening && hasMicrophone())) {
            brain.say(getString(R.string.deaf))
        }
        updateVisibility()
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateVisibility()
    }

    override fun onDestroy() {
        brain.removeListener(update)
        brain.mayHear = false
        unregisterReceiver(receiver)
        audio.removeOnModeChangedListener(onAudioMode)
        wifi.stop()
        wakeListener.stop()
        hidePet()
        super.onDestroy()
    }

    private fun updateVisibility() {
        if (!brain.settings.enabled || !canDrawOverlays(this)) {
            hidePet()
            updateHearing()
            stopSelf()
            return
        }
        if (animal != brain.settings.animal) {
            animal = brain.settings.animal
            notifications.refreshPet()
        }
        if (isScreenInUse() && !isHiddenByRotation()) {
            overlay.show()
        } else {
            hidePet()
        }
        updateHearing()
    }

    /** Nobody should be listened to by a pet they cannot see. */
    private fun hidePet() {
        brain.pauseListening()
        overlay.hide()
    }

    private fun allowHearing() {
        if (brain.mayHear || !hasMicrophone()) return
        val types = FOREGROUND_SERVICE_TYPE_SPECIAL_USE or FOREGROUND_SERVICE_TYPE_MICROPHONE
        try {
            startForeground(Notifications.PET_ID, notifications.pet(), types)
            brain.mayHear = true
        } catch (e: SecurityException) {
            Log.w("Deskpet", "The page was closed too soon", e)
        } catch (e: IllegalStateException) {
            Log.w("Deskpet", "The page was closed too soon", e)
        }
    }

    /** Listens to everything or, if the user wants that, for the pet's name; only while the pet can be seen. */
    @SuppressLint("MissingPermission") // Checked before mayHear is set, and Android restarts the app if it is taken away.
    private fun updateHearing() {
        brain.resumeListening()
        val name = if (brain.mayHear && brain.isVisible) brain.wakeWord else null
        if (name != null) wakeListener.start(name) else wakeListener.stop()
    }

    private fun hasMicrophone() = checkSelfPermission(RECORD_AUDIO) == PERMISSION_GRANTED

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
        private const val FROM_PAGE = "from page"

        /** Starts the pet if it is switched on and allowed to appear. */
        fun sync(context: Context) {
            if (context.brain.settings.enabled && canDrawOverlays(context)) {
                context.startForegroundService(
                    Intent(context, PetService::class.java).putExtra(FROM_PAGE, context is Activity),
                )
            }
        }
    }
}
