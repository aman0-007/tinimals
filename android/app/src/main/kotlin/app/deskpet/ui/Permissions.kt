package app.deskpet.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.annotation.StringRes
import app.deskpet.R

/** Something the user has to allow, with the way to ask for it. */
class Permission(@param:StringRes val reason: Int, val isGranted: () -> Boolean, val ask: () -> Unit)

/** The number of a question for the microphone. */
const val MICROPHONE = 1

/** What the pet needs, most important first. */
@SuppressLint("BatteryLife", "InlinedApi") // Installed directly, not from the Play Store.
fun Activity.permissions(): List<Permission> {
    val notifications = getSystemService(NotificationManager::class.java)
    val power = getSystemService(PowerManager::class.java)
    return listOf(
        Permission(R.string.allow_overlay, { Settings.canDrawOverlays(this) }) {
            openSetting(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
        },
        Permission(R.string.allow_microphone, { checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PERMISSION_GRANTED }) {
            if (shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) openSetting(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            else requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), MICROPHONE)
        },
        Permission(R.string.allow_notifications, notifications::areNotificationsEnabled) {
            val name = Manifest.permission.POST_NOTIFICATIONS
            // After one refusal, the settings page is the surer way.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !shouldShowRequestPermissionRationale(name)) {
                requestPermissions(arrayOf(name), 0)
            } else {
                startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName),
                )
            }
        },
        Permission(R.string.allow_background, { power.isIgnoringBatteryOptimizations(packageName) }) {
            openSetting(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
        },
        Permission(R.string.allow_full_screen, {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || notifications.canUseFullScreenIntent()
        }) {
            openSetting(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
        },
    )
}

private fun Activity.openSetting(action: String) {
    val app = Uri.fromParts("package", packageName, null)
    try {
        startActivity(Intent(action, app))
    } catch (_: ActivityNotFoundException) {
        // Some phones hide that page; the app's own settings page has a way there.
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app))
    }
}
