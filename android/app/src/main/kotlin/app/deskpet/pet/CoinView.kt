package app.deskpet.pet

import android.annotation.SuppressLint
import android.content.Context
import app.deskpet.core.Area
import app.deskpet.core.Picture
import app.deskpet.core.SpriteSheet
import app.deskpet.core.read
import kotlin.math.roundToInt

/** Whatever flies above the pet: its [coin], a die, or its hand in a game. */
@SuppressLint("ViewConstructor")
class CoinView(context: Context, var coin: SpriteSheet) : SpriteView(context, coin) {
    /** The same for all pets. */
    private val toys = SpriteSheet(context.assets.read("toys.png"), coin.width, coin.height)

    /** Returns the pet's area, made taller by what rests on its head. */
    fun show(picture: Picture, scale: Int, pet: Area, screen: Area): Area {
        if (picture.coin < 0) {
            window.hide()
            return pet
        }
        val isToy = picture.coin >= coin.count
        val wanted = if (isToy) toys else coin
        if (sheet !== wanted) sheet = wanted
        draw(if (isToy) picture.coin - coin.count else picture.coin)
        val size = sheet.width * scale
        val rest = pet.top - size
        val y = (rest - picture.coinHeight * scale).roundToInt().coerceAtLeast(screen.top)
        window.show(pet.left + (pet.width - size) / 2, y, size, size)
        return Area(pet.left, minOf(rest, pet.top), pet.width, pet.height + size)
    }
}
