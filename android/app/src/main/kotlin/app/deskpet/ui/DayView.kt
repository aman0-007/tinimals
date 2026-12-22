package app.deskpet.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import app.deskpet.R

/** A strip of 48 half hours, coloured by what the pet did in each. */
class DayView(context: Context) : View(context) {
    private var slots = ""
    private var now = 0
    private val colors = mapOf(
        's' to context.getColor(R.color.day_sleep),
        'r' to context.getColor(R.color.day_rest),
        'a' to context.getColor(R.color.day_active),
        'p' to context.getColor(R.color.day_play),
    )
    private val empty = context.getColor(R.color.day_empty)
    private val fill = Paint()
    private val ink = Paint().apply { color = context.getColor(R.color.ink) }

    init {
        minimumHeight = dp(24)
    }

    fun show(slots: String, now: Int) {
        this.slots = slots
        this.now = now
        invalidate()
    }

    override fun onMeasure(width: Int, height: Int) =
        setMeasuredDimension(MeasureSpec.getSize(width), resolveSize(minimumHeight, height))

    override fun onDraw(canvas: Canvas) {
        if (slots.isEmpty()) return
        val cell = width.toFloat() / slots.length
        slots.forEachIndexed { i, letter ->
            fill.color = colors[letter] ?: empty
            canvas.drawRect(i * cell, dp(3).toFloat(), (i + 1) * cell, height - dp(3).toFloat(), fill)
        }
        val x = (now + 0.5f) * cell
        canvas.drawRect(x - dp(1), 0f, x + dp(1), height.toFloat(), ink)
    }
}
