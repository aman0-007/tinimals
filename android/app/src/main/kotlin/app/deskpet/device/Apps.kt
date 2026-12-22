package app.deskpet.device

import android.content.Context
import android.content.Intent

/** The apps with an icon on the home screen. */
class Apps(private val context: Context) {
    class App(val name: String, val open: Intent)

    fun list(): List<App> {
        val packages = context.packageManager
        val launchers = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packages.queryIntentActivities(launchers, 0).map { found ->
            val start = Intent(launchers)
                .setClassName(found.activityInfo.packageName, found.activityInfo.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            App(found.loadLabel(packages).toString(), start)
        }
    }
}
