package app.deskpet.ui

import android.Manifest.permission.READ_CONTACTS
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.net.Uri
import android.os.Build
import android.provider.Settings
import app.deskpet.R
import app.deskpet.hands.HandsService

/** Explains what the pet can do in other apps, and where to allow it. */
class HandsCard(private val activity: Activity) {
    val view = activity.card(R.string.hands) { addView(activity.text(activity.getString(R.string.hands_help), 13f, R.color.muted)) }
    private val fixed = view.childCount

    /** Shows what is allowed now. */
    fun refresh() = with(activity) {
        view.removeViews(fixed, view.childCount - fixed)
        val isAllowed = HandsService.isAllowed(this)
        view.addView(row(getString(R.string.hands_allow), state(isAllowed) { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }))
        if (!isAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            view.addView(row(getString(R.string.hands_greyed), link(getString(R.string.app_info), ::openAppInfo)))
        }
        val hasContacts = checkSelfPermission(READ_CONTACTS) == PERMISSION_GRANTED
        view.addView(row(getString(R.string.hands_contacts), state(hasContacts) {
            if (hasContacts || shouldShowRequestPermissionRationale(READ_CONTACTS)) openAppInfo()
            else requestPermissions(arrayOf(READ_CONTACTS), 0)
        }))
        view.addView(row(getString(R.string.hands_brightness), state(Settings.System.canWrite(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.fromParts("package", packageName, null)))
        }))
        if (isAllowed) view.addView(text(getString(R.string.hands_examples), 13f, R.color.muted))
    }

    private fun state(isOn: Boolean, onClick: () -> Unit) =
        activity.link(activity.getString(if (isOn) R.string.on else R.string.allow), onClick)

    private fun openAppInfo() = activity.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null)),
    )
}
