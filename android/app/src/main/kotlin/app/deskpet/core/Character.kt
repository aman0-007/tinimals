package app.deskpet.core

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect

/** A character folder from the assets: its sprite sheet and animation list. */
class Character(assets: AssetManager, id: String) {
    val manifest: String = assets.open("$id/character.toml").use { it.readBytes().decodeToString() }
    val sheet: ByteArray = assets.open("$id/sheet.png").use { it.readBytes() }
    val width = manifestNumber("frame_width")
    val height = manifestNumber("frame_height")

    private val bitmap: Bitmap = BitmapFactory.decodeByteArray(
        sheet, 0, sheet.size, BitmapFactory.Options().apply { inScaled = false },
    )
    private val columns = bitmap.width / width
    private val paint = Paint().apply { isFilterBitmap = false }
    private val from = Rect()

    /** Draws one cell of the sheet to fill [to]. */
    fun draw(canvas: Canvas, sprite: Int, flipped: Boolean, to: Rect) {
        val x = sprite % columns * width
        val y = sprite / columns * height
        from.set(x, y, x + width, y + height)
        canvas.save()
        if (flipped) canvas.scale(-1f, 1f, to.exactCenterX(), 0f)
        canvas.drawBitmap(bitmap, from, to, paint)
        canvas.restore()
    }

    private fun manifestNumber(key: String): Int {
        val match = Regex("""(?m)^$key\s*=\s*(\d+)""").find(manifest)
        return requireNotNull(match) { "no $key in the character" }.groupValues[1].toInt()
    }
}
