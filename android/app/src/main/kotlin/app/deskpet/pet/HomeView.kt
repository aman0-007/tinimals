package app.deskpet.pet

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import app.deskpet.core.Area
import app.deskpet.core.SpriteSheet
import app.deskpet.core.read

/**
 * The house in the corner. Touches pass through. Windows lie above each other in the order they were
 * opened, so this one opens first and only turns invisible, for the pet to be in front of it.
 */
@SuppressLint("ViewConstructor")
class HomeView(context: Context, maxOpacity: Float) : SpriteView(context, SpriteSheet(context.assets.read("home.png"), WIDTH, HEIGHT)) {
    private var isMirrored = false

    init {
        window.setTouchable(false, maxOpacity)
        visibility = INVISIBLE
    }

    /** Stands in the right corner if [onRight]; a [cell] below 0 hides it. */
    fun show(cell: Int, onRight: Boolean, scale: Int, screen: Area) {
        val (width, height) = WIDTH * scale to HEIGHT * scale
        window.show(if (onRight) screen.right - width else screen.left, screen.bottom - height, width, height)
        visibility = if (cell < 0) INVISIBLE else VISIBLE
        if (cell < 0) return
        if (isMirrored != onRight) invalidate()
        isMirrored = onRight
        draw(cell)
    }

    override fun onDraw(canvas: Canvas) {
        if (isMirrored) canvas.scale(-1f, 1f, width / 2f, 0f)
        super.onDraw(canvas)
    }

    companion object {
        private const val WIDTH = 72
        private const val HEIGHT = 44

        /** The middle of the cushion, counted from the wall. */
        const val CUSHION = 42
    }
}
