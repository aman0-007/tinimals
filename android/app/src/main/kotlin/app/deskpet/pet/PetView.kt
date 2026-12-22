package app.deskpet.pet

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import app.deskpet.R
import app.deskpet.core.Character
import kotlin.math.hypot

/** Draws the pet and turns touches into gestures, in screen coordinates. */
@SuppressLint("ViewConstructor")
class PetView(context: Context, character: Character, private val gestures: Gestures) : View(context) {
    interface Gestures {
        fun onTap()
        fun onDoubleTap()
        fun onHold()
        fun onGrab(x: Float, y: Float)
        fun onDrag(x: Float, y: Float)
        /** Speeds are in pixels per second. */
        fun onRelease(vx: Float, vy: Float)
    }

    private enum class Touch { NONE, PRESSED, DRAGGING }

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val bounds = Rect()
    private val hold = Runnable {
        touch = Touch.NONE
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        gestures.onHold()
    }
    var character = character
        set(value) {
            field = value
            invalidate()
        }
    private var touch = Touch.NONE
    private var lastTap = 0L
    private var startX = 0f
    private var startY = 0f
    private var tracker: VelocityTracker? = null
    private var sprite = 0
    private var flipped = false
    private var lamp = 0
    private var headset = false

    init {
        contentDescription = context.getString(R.string.pet_description)
    }

    fun show(sprite: Int, flipped: Boolean, lamp: Int, headset: Boolean) {
        if (sprite == this.sprite && flipped == this.flipped && lamp == this.lamp && headset == this.headset) return
        this.headset = headset
        this.lamp = lamp
        this.sprite = sprite
        this.flipped = flipped
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        bounds.set(0, 0, width, height)
        character.draw(canvas, sprite, flipped, bounds, lamp, headset)
    }

    override fun performClick(): Boolean {
        super.performClick()
        val now = SystemClock.uptimeMillis()
        val isSecond = now - lastTap < ViewConfiguration.getDoubleTapTimeout()
        lastTap = if (isSecond) 0 else now
        if (isSecond) gestures.onDoubleTap() else gestures.onTap()
        return true
    }

    @SuppressLint("ClickableViewAccessibility") // performClick is called in finish().
    override fun onTouchEvent(event: MotionEvent): Boolean {
        track(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> press(event)
            MotionEvent.ACTION_MOVE -> move(event)
            MotionEvent.ACTION_UP -> finish(cancelled = false)
            MotionEvent.ACTION_CANCEL -> finish(cancelled = true)
        }
        return true
    }

    override fun onDetachedFromWindow() {
        finish(cancelled = true)
        super.onDetachedFromWindow()
    }

    private fun press(event: MotionEvent) {
        touch = Touch.PRESSED
        startX = event.rawX
        startY = event.rawY
        postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
    }

    private fun move(event: MotionEvent) {
        if (touch == Touch.PRESSED && hypot(event.rawX - startX, event.rawY - startY) > slop) {
            removeCallbacks(hold)
            touch = Touch.DRAGGING
            gestures.onGrab(startX, startY)
        }
        if (touch == Touch.DRAGGING) gestures.onDrag(event.rawX, event.rawY)
    }

    private fun finish(cancelled: Boolean) {
        removeCallbacks(hold)
        val ended = touch
        touch = Touch.NONE
        val speed = tracker?.apply { computeCurrentVelocity(1000) }
        val (vx, vy) = if (cancelled || speed == null) 0f to 0f else speed.xVelocity to speed.yVelocity
        tracker?.recycle()
        tracker = null
        when (ended) {
            Touch.PRESSED -> if (!cancelled) performClick()
            Touch.DRAGGING -> gestures.onRelease(vx, vy)
            Touch.NONE -> {}
        }
    }

    /** Follows the finger on the screen, because the window moves along with it. */
    private fun track(event: MotionEvent) {
        val onScreen = MotionEvent.obtain(event)
        onScreen.offsetLocation(event.rawX - event.x, event.rawY - event.y)
        val tracker = tracker ?: VelocityTracker.obtain().also { tracker = it }
        tracker.addMovement(onScreen)
        onScreen.recycle()
    }
}
