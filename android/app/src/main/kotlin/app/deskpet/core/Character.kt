package app.deskpet.core

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect

/** A character folder from the assets: its sprites, animations, headlamp, headset and coin. */
class Character(assets: AssetManager, id: String) {
    val manifest: String = assets.read("$id/character.toml").decodeToString()
    val sheet: ByteArray = assets.read("$id/sheet.png")
    val width = manifestNumber("frame_width")
    val height = manifestNumber("frame_height")

    private val body = SpriteSheet(sheet, width, height)
    /** The same cells as the body, once for each brightness. */
    private val lamp = SpriteSheet(assets.read("$id/lamp.png"), width, height)

    /** The same cells as the body. */
    private val headset = SpriteSheet(assets.read("$id/headset.png"), width, height)

    val coin = SpriteSheet(assets.read("$id/coin.png"), COIN_SIZE, COIN_SIZE)

    /** Draws one cell to fill [to], wearing the lamp if [brightness] is above 0. */
    fun draw(canvas: Canvas, sprite: Int, flipped: Boolean, to: Rect, brightness: Int = 0, hasHeadset: Boolean = false) {
        body.draw(canvas, sprite, flipped, to)
        if (hasHeadset) headset.draw(canvas, sprite, flipped, to)
        if (brightness > 0) lamp.draw(canvas, sprite + (brightness - 1) * body.count, flipped, to)
    }

    /** One cell as a picture of its own. */
    fun picture(sprite: Int): Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
        draw(Canvas(it), sprite, false, Rect(0, 0, width, height))
    }

    private companion object {
        const val COIN_SIZE = 18
    }

    private fun manifestNumber(key: String): Int {
        val match = Regex("""(?m)^$key\s*=\s*(\d+)""").find(manifest)
        return requireNotNull(match) { "no $key in the character" }.groupValues[1].toInt()
    }
}

fun AssetManager.read(path: String): ByteArray = open(path).use { it.readBytes() }
