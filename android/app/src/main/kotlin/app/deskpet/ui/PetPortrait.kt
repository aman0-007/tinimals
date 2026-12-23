package app.deskpet.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.view.View
import app.deskpet.core.Area
import app.deskpet.core.Character

/** A still picture of the pet inside the app's own screens. */
@SuppressLint("ViewConstructor")
class PetPortrait(context: Context, character: Character, private val sprite: Int) : View(context) {
    private val bounds = Rect()
    var character = character
        set(value) {
            field = value
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        val scale = minOf(width / character.width, height / character.height)
        val w = character.width * scale
        val h = character.height * scale
        val cell = character.cellAround(Area((width - w) / 2, height - h, w, h))
        bounds.set(cell.left, cell.top, cell.left + cell.width, cell.top + cell.height)
        character.draw(canvas, sprite, false, bounds)
    }

    companion object {
        /** Cells in every animal's sheet. */
        const val SITTING = 30
        const val HAPPY = 42
    }
}
