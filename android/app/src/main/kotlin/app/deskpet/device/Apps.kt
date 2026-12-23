package app.deskpet.device

import android.content.Context
import android.content.Intent
import java.util.concurrent.Executor

/** The apps with an icon on the home screen. */
class Apps(private val context: Context, private val worker: Executor) {
    class App(val name: String, val open: Intent)

    @Volatile
    private var known: List<App>? = null

    /** Quick after a [refresh]: reading the names of all apps takes a while. */
    fun list(): List<App> = known ?: load().also { known = it }

    /** What the user calls the app with this [packageName], or empty for parts of Android. */
    fun nameOf(packageName: String) = list().firstOrNull { it.open.component?.packageName == packageName }?.name.orEmpty()

    /** Looks for new apps in the background. */
    fun refresh() = worker.execute { known = load() }

    private fun load(): List<App> {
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
