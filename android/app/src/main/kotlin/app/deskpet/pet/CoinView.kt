package app.deskpet.pet

import android.annotation.SuppressLint
import android.content.Context
import app.deskpet.core.Area
import app.deskpet.core.Picture
import app.deskpet.core.SpriteSheet
import kotlin.math.roundToInt

/** The flipped coin, which flies above the pet. */
@SuppressLint("ViewConstructor")
class CoinView(context: Context, coin: SpriteSheet) : SpriteView(context, coin) {
    /** Returns the pet's area, made taller by a coin resting on its head. */
    fun show(picture: Picture, scale: Int, pet: Area, screen: Area): Area {
        if (picture.coin < 0) {
            window.hide()
            return pet
        }
        draw(picture.coin)
        val size = sheet.width * scale
        val rest = pet.top - size
        val y = (rest - picture.coinHeight * scale).roundToInt().coerceAtLeast(screen.top)
        window.show(pet.left + (pet.width - size) / 2, y, size, size)
        return Area(pet.left, minOf(rest, pet.top), pet.width, pet.height + size)
    }
}
