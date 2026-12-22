package app.deskpet.pet

import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.view.View
import app.deskpet.core.Area
import app.deskpet.core.Picture
import app.deskpet.core.SpriteSheet
import kotlin.math.roundToInt

/** The flipped coin, in a window of its own because it flies above the pet. */
class CoinView(context: Context, private val coin: SpriteSheet) : View(context) {
    private val window = OverlayWindow(context, this)
    private val bounds = Rect()
    private var sprite = 0

    /** Returns the pet's area, made taller by a coin resting on its head. */
    fun show(picture: Picture, scale: Int, pet: Area, screen: Area): Area {
        if (picture.coin < 0) {
            window.hide()
            return pet
        }
        if (picture.coin != sprite) {
            sprite = picture.coin
            invalidate()
        }
        val size = coin.width * scale
        val rest = pet.top - size
        val y = (rest - picture.coinHeight * scale).roundToInt().coerceAtLeast(screen.top)
        window.show(pet.left + (pet.width - size) / 2, y, size, size)
        return Area(pet.left, minOf(rest, pet.top), pet.width, pet.height + size)
    }

    fun hide() = window.hide()

    override fun onDraw(canvas: Canvas) {
        bounds.set(0, 0, width, height)
        coin.draw(canvas, sprite, false, bounds)
    }
}
