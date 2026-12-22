package app.deskpet.pet

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.View
import android.view.animation.DecelerateInterpolator
import app.deskpet.R
import app.deskpet.camera.Photo
import app.deskpet.core.Area
import kotlin.math.roundToInt

/** A small instant photo that slides out of the pet's camera. A tap opens it. */
@SuppressLint("ViewConstructor")
class PrintView(context: Context, private val onOpen: (Photo) -> Unit) : View(context) {
    private val window = OverlayWindow(context, this)
    private val ink = Paint().apply { color = context.getColor(R.color.ink) }
    private val paper = Paint().apply { color = context.getColor(R.color.paper) }
    private val smooth = Paint().apply { isFilterBitmap = true }
    private val inside = Rect()
    private val end = Runnable { animate().alpha(0f).setDuration(300).withEndAction(::hide) }
    private var slide: ValueAnimator? = null
    private var photo: Photo? = null
    private var pixel = 1
    private var goesLeft = false
    /** How far it is out of the camera, from 0 to 1. */
    private var out = 0f

    init {
        contentDescription = context.getString(R.string.open_photo)
        setOnClickListener {
            photo?.let(onOpen)
            hide()
        }
    }

    /** [scale] is the size of a sprite pixel, and [goesLeft] where the camera points. */
    fun show(photo: Photo, pet: Area, scale: Int, goesLeft: Boolean, screen: Area) {
        hide()
        this.photo = photo
        this.goesLeft = goesLeft
        pixel = scale
        val fit = PICTURE * scale / maxOf(photo.small.width, photo.small.height).toFloat()
        val width = (photo.small.width * fit).roundToInt() + 2 * EDGE * scale
        val height = (photo.small.height * fit).roundToInt() + (EDGE + FOOT) * scale
        val left = if (goesLeft) pet.right - CAMERA_FRONT * scale - width else pet.left + CAMERA_FRONT * scale
        val top = (pet.bottom - height).coerceAtLeast(screen.top)
        alpha = 1f
        out = 0f
        window.show(left, top, width, height)
        slide = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = SLIDE_MILLIS
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                out = it.animatedValue as Float
                invalidate()
            }
            start()
        }
        postDelayed(end, SLIDE_MILLIS + SHOWN_MILLIS)
    }

    fun hide() {
        removeCallbacks(end)
        slide?.cancel()
        slide = null
        animate().cancel()
        window.hide()
        photo = null
    }

    /** Grows as it comes out; the part still inside the camera lies outside the window. */
    override fun onDraw(canvas: Canvas) {
        val small = photo?.small ?: return
        val size = START_SIZE + (1 - START_SIZE) * out
        val hidden = (1 - out) * width * size
        val x = if (goesLeft) width - width * size + hidden else -hidden
        val lens = height - CAMERA_HEIGHT * pixel - height * size / 2
        canvas.translate(x, (lens * (1 - out)).coerceAtLeast(0f))
        canvas.scale(size, size)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), ink)
        val line = pixel / 2f
        canvas.drawRect(line, line, width - line, height - line, paper)
        inside.set(EDGE * pixel, EDGE * pixel, width - EDGE * pixel, height - FOOT * pixel)
        canvas.drawBitmap(small, null, inside, smooth)
    }

    private companion object {
        // In sprite pixels: where the camera is in the pose, and the size of the print.
        const val CAMERA_FRONT = 35
        const val CAMERA_HEIGHT = 12
        const val PICTURE = 26
        const val EDGE = 2
        const val FOOT = 5
        const val START_SIZE = 0.3f
        const val SLIDE_MILLIS = 1100L
        const val SHOWN_MILLIS = 4000L
    }
}
