package app.deskpet.pet

import android.annotation.SuppressLint
import android.content.Context
import app.deskpet.core.Area
import app.deskpet.core.SpriteSheet
import app.deskpet.core.read

/** The weather above the pet, or the notes of the music it hears. Touches pass through. */
@SuppressLint("ViewConstructor")
class SkyView(context: Context, maxOpacity: Float) : SpriteView(context, SpriteSheet(context.assets.read("sky.png"), WIDTH, HEIGHT)) {
    init {
        window.setTouchable(false, maxOpacity)
    }

    /** Returns the pet's area with the sky on top; a [cell] below 0 is a clear view. */
    fun show(cell: Int, scale: Int, pet: Area, screen: Area): Area {
        val (width, height) = WIDTH * scale to HEIGHT * scale
        val top = pet.top - height
        if (cell < 0 || top < screen.top) {
            window.hide()
            return pet
        }
        draw(cell)
        val x = (pet.left + (pet.width - width) / 2).coerceIn(screen.left, maxOf(screen.left, screen.right - width))
        window.show(x, top, width, height)
        return Area(pet.left, top, pet.width, pet.height + height)
    }

    private companion object {
        const val WIDTH = 30
        const val HEIGHT = 20
    }
}
