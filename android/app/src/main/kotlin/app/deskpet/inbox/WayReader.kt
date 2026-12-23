package app.deskpet.inbox

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.service.notification.StatusBarNotification
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import app.deskpet.ui.dp

/** The way to go, as a map app writes it in its notification: what it says, and its picture of the turn. */
class Way(val lines: List<String>, val turn: Bitmap?)

/** Reads the notification that a map app shows while it leads the way. */
class WayReader(private val context: Context) {
    fun isWay(posted: StatusBarNotification) = posted.isOngoing &&
        (posted.notification.category == Notification.CATEGORY_NAVIGATION || posted.packageName == MAPS)

    /** Null if it says nothing about the way. */
    fun read(posted: StatusBarNotification): Way? {
        val notification = posted.notification
        val extras = notification.extras
        val lines = listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT, Notification.EXTRA_SUB_TEXT)
            .mapNotNull { extras.getCharSequence(it)?.toString()?.trim() }.filter { it.isNotEmpty() }.distinct()
            .ifEmpty { drawn(notification) }
        // Maps has other lasting notifications, such as for downloads or a shared location.
        if (posted.notification.category != Notification.CATEGORY_NAVIGATION && lines.none(DISTANCE::containsMatchIn)) return null
        return Way(lines, picture(notification)).takeIf { lines.isNotEmpty() }
    }

    /** Some versions of Maps draw the notification themselves. */
    @Suppress("DEPRECATION")
    private fun drawn(notification: Notification): List<String> {
        val views = notification.bigContentView ?: notification.contentView ?: return emptyList()
        return try {
            texts(views.apply(context, FrameLayout(context)))
        } catch (e: RuntimeException) {
            // Made of parts that only Maps itself or a newer Android knows.
            Log.i("Deskpet", "Cannot read the way", e)
            emptyList()
        }
    }

    private fun texts(view: View): List<String> = when {
        view.visibility != View.VISIBLE -> emptyList()
        view is TextView -> listOfNotNull(view.text?.toString()?.trim()?.takeIf { it.isNotEmpty() })
        view is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun picture(notification: Notification): Bitmap? {
        val drawable = notification.getLargeIcon()?.loadDrawable(context) ?: return null
        val size = context.dp(TURN_SIZE)
        return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also {
            drawable.setBounds(0, 0, size, size)
            drawable.draw(android.graphics.Canvas(it))
        }
    }

    private companion object {
        const val MAPS = "com.google.android.apps.maps"
        const val TURN_SIZE = 30
        val DISTANCE = Regex("""\d\s?(m|km|ft|mi|yd|metres|meters)\b""")
    }
}
