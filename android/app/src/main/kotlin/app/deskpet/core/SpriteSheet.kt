package app.deskpet.core

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect

/** A PNG of equally sized cells, counted left to right, top to bottom. */
class SpriteSheet(png: ByteArray, val width: Int, val height: Int) {
    private val bitmap: Bitmap = BitmapFactory.decodeByteArray(
        png, 0, png.size, BitmapFactory.Options().apply { inScaled = false },
    )
    private val columns = bitmap.width / width
    private val paint = Paint().apply { isFilterBitmap = false }
    private val from = Rect()

    val count = columns * (bitmap.height / height)

    /** Draws one cell to fill [to]. */
    fun draw(canvas: Canvas, sprite: Int, flipped: Boolean, to: Rect) {
        val x = sprite % columns * width
        val y = sprite / columns * height
        from.set(x, y, x + width, y + height)
        canvas.save()
        if (flipped) canvas.scale(-1f, 1f, to.exactCenterX(), 0f)
        canvas.drawBitmap(bitmap, from, to, paint)
        canvas.restore()
    }
}
