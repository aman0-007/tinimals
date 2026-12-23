package app.deskpet.hands

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.GestureDescription.StrokeDescription
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Display
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import app.deskpet.core.Area
import app.deskpet.core.Touch
import app.deskpet.ui.HelperActivity
import java.io.ByteArrayOutputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Android's permission to see and touch other apps. It asks for no events, so
 * it does nothing at all until the user wants something done.
 */
class HandsService : AccessibilityService(), Phone {
    override fun onServiceConnected() {
        connected = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        connected = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        connected = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {}
    override fun onInterrupt() {}

    override val isCovered get() = HelperActivity.isInFront

    override fun screen(): Screen? {
        if (isCovered) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) clearCache()
        return rootInActiveWindow?.let(::screenOf)
    }

    override fun app() = if (isCovered) null else rootInActiveWindow?.packageName?.toString()

    override fun press(key: Touch.Key) {
        when (key) {
            Touch.Key.BACK -> performGlobalAction(GLOBAL_ACTION_BACK)
            Touch.Key.HOME -> performGlobalAction(GLOBAL_ACTION_HOME)
            Touch.Key.RECENTS, Touch.Key.LAST_APP, Touch.Key.CLOSE_ALL -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            Touch.Key.NOTIFICATIONS -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
            Touch.Key.QUICK_SETTINGS -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
            Touch.Key.CLOSE_SHADE -> performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
            Touch.Key.LOCK -> performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            Touch.Key.SCREENSHOT -> performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
            Touch.Key.VOLUME_UP -> changeVolume(AudioManager.ADJUST_RAISE)
            Touch.Key.VOLUME_DOWN -> changeVolume(AudioManager.ADJUST_LOWER)
            Touch.Key.MUTE -> changeVolume(AudioManager.ADJUST_MUTE)
            Touch.Key.UNMUTE -> changeVolume(AudioManager.ADJUST_UNMUTE)
            Touch.Key.BRIGHTNESS_UP -> brighten(true)
            Touch.Key.BRIGHTNESS_DOWN -> brighten(false)
            Touch.Key.SPLIT_SCREEN -> performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)
            Touch.Key.POWER_MENU -> performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
            Touch.Key.ALL_APPS -> performGlobalAction(GLOBAL_ACTION_ACCESSIBILITY_ALL_APPS)
        }
    }

    /** Of music and videos; calls and alarms stay as they are. */
    private fun changeVolume(how: Int) = getSystemService(AudioManager::class.java)
        .adjustStreamVolume(AudioManager.STREAM_MUSIC, how, AudioManager.FLAG_SHOW_UI)

    override fun brighten(isUp: Boolean): Boolean {
        if (!Settings.System.canWrite(this)) return false
        val now = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, BRIGHTEST / 2)
        // Eyes notice the same share of the light, not the same amount.
        val next = (if (isUp) now * 1.8f + 5 else now / 1.8f - 3).roundToInt().coerceIn(DARKEST, BRIGHTEST)
        Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        return Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, next)
    }

    override fun tap(x: Int, y: Int) = draw(TAP_MILLIS) { moveTo(x.toFloat(), y.toFloat()) }
    override fun hold(x: Int, y: Int) = draw(HOLD_MILLIS) { moveTo(x.toFloat(), y.toFloat()) }

    override fun doubleTap(x: Int, y: Int) {
        val spot = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        dispatch(StrokeDescription(spot, 0, TAP_MILLIS), StrokeDescription(spot, 2 * TAP_MILLIS, TAP_MILLIS))
    }

    override fun zoom(closer: Boolean) {
        val (x, y) = width / 2f to height / 2f
        fun finger(side: Int): StrokeDescription {
            val (near, far) = x + side * width * 0.08f to x + side * width * 0.36f
            val path = Path().apply {
                moveTo(if (closer) near else far, y)
                lineTo(if (closer) far else near, y)
            }
            return StrokeDescription(path, 0, SWIPE_MILLIS)
        }
        dispatch(finger(-1), finger(1))
    }

    override fun swipe(fromX: Int, fromY: Int, toX: Int, toY: Int) = draw(SWIPE_MILLIS) {
        moveTo(fromX.toFloat(), fromY.toFloat())
        lineTo(toX.toFloat(), toY.toFloat())
    }

    /** Waits for Android, so not on the main thread. */
    override fun photograph(sharp: Boolean): ByteArray? {
        val answer = CompletableFuture<ByteArray?>()
        takeScreenshot(Display.DEFAULT_DISPLAY, Runnable::run, object : TakeScreenshotCallback {
            override fun onSuccess(shot: ScreenshotResult) {
                answer.complete(shot.hardwareBuffer.use { Bitmap.wrapHardwareBuffer(it, shot.colorSpace)?.let { picture -> jpegOf(picture, if (sharp) picture.width else PHOTO_WIDTH) } })
            }

            override fun onFailure(code: Int) {
                answer.complete(null)
            }
        })
        return runCatching { answer.get(PHOTO_MILLIS, TimeUnit.MILLISECONDS) }.getOrNull()
    }

    private fun jpegOf(shot: Bitmap, width: Int): ByteArray {
        val copy = shot.copy(Bitmap.Config.ARGB_8888, false)
        val height = copy.height * width / copy.width
        return ByteArrayOutputStream().also {
            Bitmap.createScaledBitmap(copy, width, height, true).compress(Bitmap.CompressFormat.JPEG, if (width == PHOTO_WIDTH) 70 else 90, it)
        }.toByteArray()
    }

    private val bounds get() = getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
    override val width get() = bounds.width()
    override val height get() = bounds.height()

    private fun draw(millis: Long, path: Path.() -> Unit) {
        dispatch(StrokeDescription(Path().apply(path), 0, millis))
    }

    private fun dispatch(vararg fingers: StrokeDescription) {
        val gesture = GestureDescription.Builder()
        fingers.forEach(gesture::addStroke)
        dispatchGesture(gesture.build(), null, null)
    }

    companion object {
        private const val TAP_MILLIS = 60L
        private const val SWIPE_MILLIS = 300L
        private const val HOLD_MILLIS = 900L
        private const val PHOTO_MILLIS = 3_000L
        private const val PHOTO_WIDTH = 720
        private const val DARKEST = 4
        private const val BRIGHTEST = 255

        /** Set while the user allows it. */
        @Volatile
        var connected: HandsService? = null
            private set

        /** Android may need a moment to connect after the user has switched it on. */
        fun isAllowed(context: Context): Boolean {
            val allowed = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            val own = ComponentName(context, HandsService::class.java)
            return allowed.orEmpty().split(':').any { ComponentName.unflattenFromString(it) == own }
        }
    }
}

private const val MOST_ELEMENTS = 1500

/** Copies what is visible below [root]. */
internal fun screenOf(root: AccessibilityNodeInfo): Screen {
    val elements = mutableListOf<Element>()
    fun add(node: AccessibilityNodeInfo, parent: Element?) {
        if (!node.isVisibleToUser || elements.size >= MOST_ELEMENTS) return
        val element = Node(node, parent)
        elements += element
        for (i in 0 until node.childCount) node.getChild(i)?.let { add(it, element) }
    }
    add(root, null)
    return Screen(root.packageName?.toString().orEmpty(), elements)
}

private class Node(private val node: AccessibilityNodeInfo, override val parent: Element?) : Element {
    override val label = (node.text?.takeIf { it.isNotBlank() } ?: node.contentDescription ?: node.hintText ?: "").toString()
    override val isText = !node.text.isNullOrBlank() && !node.isShowingHintText
    override val id = node.viewIdResourceName?.substringAfterLast('/').orEmpty()
    override val area = areaOf(node)
    override val isClickable = node.isClickable
    override val isEditable = node.isEditable
    override val isPassword = node.isPassword
    override val isFocused = node.isFocused
    override val isScrollable = node.isScrollable
    override val typed = node.text?.toString().orEmpty().let { if (node.isShowingHintText || it == node.hintText?.toString()) "" else it }

    override fun click() = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)

    override fun write(text: String): Boolean {
        if (isPassword) return false
        val words = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        if (!isFocused) node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, words)
    }

    override fun enter() = node.performAction(AccessibilityAction.ACTION_IME_ENTER.id)

    override fun hold() = node.isLongClickable && node.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)

    override fun edit(how: Touch.Edit): Boolean {
        if (isPassword) return false
        if (!isFocused) node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val selectAll = { select(0, typed.length) }
        return when (how) {
            Touch.Edit.SELECT_ALL -> selectAll()
            Touch.Edit.PASTE -> node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            // Without a selection, everything is meant.
            Touch.Edit.COPY -> (hasSelection() || selectAll()) && node.performAction(AccessibilityNodeInfo.ACTION_COPY)
            Touch.Edit.CUT -> (hasSelection() || selectAll()) && node.performAction(AccessibilityNodeInfo.ACTION_CUT)
        }
    }

    private fun hasSelection() = node.refresh() && node.textSelectionStart != node.textSelectionEnd

    private fun select(start: Int, end: Int) = node.performAction(
        AccessibilityNodeInfo.ACTION_SET_SELECTION,
        Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, start)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, end)
        },
    )

    override fun scroll(forward: Boolean) = node.performAction(
        if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD,
    )

    override fun dismiss(): Boolean {
        val actions = node.actionList
        val action = actions.firstOrNull { it.id == AccessibilityNodeInfo.ACTION_DISMISS }
            ?: actions.firstOrNull { it.label?.toString().equals("close", ignoreCase = true) }
        return action != null && node.performAction(action.id)
    }

    override fun isStillThere() = node.refresh() && areaOf(node) == area && node.isVisibleToUser
}

private fun areaOf(node: AccessibilityNodeInfo): Area {
    val bounds = Rect().also(node::getBoundsInScreen)
    return Area(bounds.left, bounds.top, bounds.width(), bounds.height())
}
