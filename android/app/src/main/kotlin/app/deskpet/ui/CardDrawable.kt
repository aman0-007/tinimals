package app.deskpet.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import app.deskpet.R

/** A paper card with a dark edge and cut pixel corners, like on the PC. */
class CardDrawable(context: Context, private val tail: Int = 0, fill: Int = context.getColor(R.color.paper)) : Drawable() {
    private val pixel = context.dp(2).toFloat()
    private val ink = Paint().apply { color = context.getColor(R.color.ink) }
    private val paper = Paint().apply { color = fill }

    override fun draw(canvas: Canvas) {
        val left = bounds.left.toFloat()
        val top = bounds.top.toFloat()
        val right = bounds.right.toFloat()
        val bottom = bounds.bottom.toFloat() - tail
        fun box(inset: Float, cut: Float, paint: Paint) {
            canvas.drawRect(left + inset + cut, top + inset, right - inset - cut, bottom - inset, paint)
            canvas.drawRect(left + inset, top + inset + cut, right - inset, bottom - inset - cut, paint)
        }
        box(0f, pixel, ink)
        box(pixel, pixel, paper)
        if (tail > 0) drawTail(canvas, (left + right) / 2, bottom)
    }

    private fun drawTail(canvas: Canvas, middle: Float, bottom: Float) {
        val rows = (tail / pixel).toInt()
        for (row in 0..rows) {
            val half = (rows - row + 1) * pixel
            val y = bottom - pixel + row * pixel
            canvas.drawRect(middle - half, y, middle + half, y + pixel, ink)
            if (half > pixel) canvas.drawRect(middle - half + pixel, y, middle + half - pixel, y + pixel, paper)
        }
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
