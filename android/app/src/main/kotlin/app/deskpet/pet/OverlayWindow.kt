package app.deskpet.pet

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams

/** A borderless window over all apps, positioned in screen pixels. */
class OverlayWindow(context: Context, private val view: View, flags: Int = 0) {
    private val manager = context.getSystemService(WindowManager::class.java)
    private val params = LayoutParams(
        LayoutParams.WRAP_CONTENT,
        LayoutParams.WRAP_CONTENT,
        LayoutParams.TYPE_APPLICATION_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL or
            LayoutParams.FLAG_LAYOUT_NO_LIMITS or LayoutParams.FLAG_LAYOUT_IN_SCREEN or flags,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        fitInsetsTypes = 0
        disableMoveAnimation()
    }

    val isShown get() = view.parent != null

    /** Shows the window, or moves it if it is already up. */
    fun show(x: Int, y: Int, width: Int, height: Int) {
        if (isShown && params.x == x && params.y == y && params.width == width && params.height == height) return
        params.x = x
        params.y = y
        params.width = width
        params.height = height
        apply()
    }

    /**
     * Lets touches through to the app below. Android only allows that for
     * windows that are slightly see-through.
     */
    fun setTouchable(touchable: Boolean, maxOpacity: Float) {
        val flag = LayoutParams.FLAG_NOT_TOUCHABLE
        val flags = if (touchable) params.flags and flag.inv() else params.flags or flag
        if (flags == params.flags) return
        params.flags = flags
        params.alpha = if (touchable) 1f else maxOpacity
        if (isShown) apply()
    }

    fun hide() {
        if (isShown) manager.removeViewImmediate(view)
    }

    private fun apply() = if (isShown) manager.updateViewLayout(view, params) else manager.addView(view, params)

    /** Otherwise the system would smear every step into a slide of its own. */
    private fun LayoutParams.disableMoveAnimation() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            setCanPlayMoveAnimation(false)
            return
        }
        // Before Android 14 the same switch exists but is not public.
        runCatching {
            val field = LayoutParams::class.java.getField("privateFlags")
            field.setInt(this, field.getInt(this) or PRIVATE_FLAG_NO_MOVE_ANIMATION)
        }
    }

    private companion object {
        const val PRIVATE_FLAG_NO_MOVE_ANIMATION = 0x40
    }
}
