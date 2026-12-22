package app.deskpet.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.view.View
import app.deskpet.core.Character

/** A still picture of the pet inside the app's own screens. */
@SuppressLint("ViewConstructor")
class FoxView(context: Context, private val character: Character, private val sprite: Int) : View(context) {
    private val bounds = Rect()

    override fun onDraw(canvas: Canvas) {
        val scale = minOf(width / character.width, height / character.height)
        val w = character.width * scale
        val h = character.height * scale
        bounds.set(0, 0, w, h)
        bounds.offset((width - w) / 2, height - h)
        character.draw(canvas, sprite, false, bounds)
    }

    companion object {
        /** Cells in the fox's sheet. */
        const val SITTING = 30
        const val HAPPY = 42
    }
}
