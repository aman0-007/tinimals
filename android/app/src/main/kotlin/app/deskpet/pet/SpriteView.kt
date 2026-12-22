package app.deskpet.pet

import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.view.View
import app.deskpet.core.SpriteSheet

/** One cell of a [sheet], in a window of its own above the pet. */
abstract class SpriteView(context: Context, sheet: SpriteSheet) : View(context) {
    protected val window = OverlayWindow(context, this)
    private val bounds = Rect()
    private var sprite = 0

    var sheet = sheet
        set(value) {
            field = value
            invalidate()
        }

    protected fun draw(sprite: Int) {
        if (sprite == this.sprite) return
        this.sprite = sprite
        invalidate()
    }

    fun hide() = window.hide()

    override fun onDraw(canvas: Canvas) {
        bounds.set(0, 0, width, height)
        sheet.draw(canvas, sprite, false, bounds)
    }
}
