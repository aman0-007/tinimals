package app.deskpet.core

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.util.LruCache
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** What the pet has on: the lamp's brightness, a headset, and the numbers of its [outfit] and [sweater] in clothes*.png. 0 is nothing. */
data class Wears(val lamp: Int = 0, val headset: Boolean = false, val outfit: Int = 0, val sweater: Int = 0)

/** A character folder from the assets: its sprites, animations, clothes, coin and sound. */
class Character(assets: AssetManager, id: String) {
    val manifest: String = assets.read("$id/character.toml").decodeToString()
    val sheet: ByteArray = assets.read("$id/sheet.png")
    private val cellWidth = manifestNumber("frame_width")
    private val cellHeight = manifestNumber("frame_height")
    private val above = manifestNumber("room_above")
    private val beside = manifestNumber("room_beside")

    /** The size of the pet itself. Hats, ears and tails may reach beyond it. */
    val width = cellWidth - 2 * beside
    val height = cellHeight - above

    private val body = SpriteSheet(sheet, cellWidth, cellHeight)
    /** The same cells as the body, once for each brightness. */
    private val lamp = SpriteSheet(assets.read("$id/lamp.png"), cellWidth, cellHeight)

    /** The same cells as the body. */
    private val headset = SpriteSheet(assets.read("$id/headset.png"), cellWidth, cellHeight)

    /** By number, each with the same cells as the body. Only what is worn now stays in memory. */
    private val clothes = LruCache<Int, SpriteSheet>(WORN_AT_ONCE)
    private val readClothes = { number: Int -> SpriteSheet(assets.read("$id/clothes$number.png"), cellWidth, cellHeight) }

    /** The sound of its special move, as mono samples. */
    val signature: ShortArray by lazy {
        val samples = ByteBuffer.wrap(assets.read("$id/signature.wav")).order(ByteOrder.LITTLE_ENDIAN).position(WAV_HEADER)
        (samples as ByteBuffer).asShortBuffer().let { ShortArray(it.remaining()).also(it::get) }
    }

    val coin = SpriteSheet(assets.read("$id/coin.png"), COIN_SIZE, COIN_SIZE)

    /** Everything that may be drawn for a pet that is itself at [pet]. */
    fun cellAround(pet: Area): Area {
        val scale = pet.width / width
        return Area(pet.left - beside * scale, pet.top - above * scale, cellWidth * scale, cellHeight * scale)
    }

    /** Draws one cell to fill [to], with what the pet wears. */
    fun draw(canvas: Canvas, sprite: Int, flipped: Boolean, to: Rect, wears: Wears = Wears()) {
        body.draw(canvas, sprite, flipped, to)
        for (number in intArrayOf(wears.sweater, wears.outfit)) {
            if (number > 0) (clothes[number] ?: readClothes(number).also { clothes.put(number, it) }).draw(canvas, sprite, flipped, to)
        }
        if (wears.headset) headset.draw(canvas, sprite, flipped, to)
        if (wears.lamp > 0) lamp.draw(canvas, sprite + (wears.lamp - 1) * body.count, flipped, to)
    }

    /** One cell as a picture of its own. */
    fun picture(sprite: Int): Bitmap = Bitmap.createBitmap(cellWidth, cellHeight, Bitmap.Config.ARGB_8888).also {
        draw(Canvas(it), sprite, false, Rect(0, 0, cellWidth, cellHeight))
    }

    private companion object {
        const val WORN_AT_ONCE = 2
        const val COIN_SIZE = 18
        const val WAV_HEADER = 44
    }

    private fun manifestNumber(key: String): Int {
        val match = Regex("""(?m)^$key\s*=\s*(\d+)""").find(manifest)
        return requireNotNull(match) { "no $key in the character" }.groupValues[1].toInt()
    }
}

fun AssetManager.read(path: String): ByteArray = open(path).use { it.readBytes() }
