package app.deskpet.pet

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import app.deskpet.R
import app.deskpet.hands.Mark
import app.deskpet.ui.dp

/** Numbers on everything that can be tapped. Touches go through to the app below. */
@SuppressLint("ViewConstructor")
class MarksView(context: Context, opacity: Float) : View(context) {
    private val window = OverlayWindow(context, this).apply { setTouchable(false, opacity) }
    private var marks = emptyList<Mark>()
    private val ink = Paint().apply { color = context.getColor(R.color.ink) }
    private val fill = Paint().apply { color = context.getColor(R.color.accent) }
    private val digits = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.ink)
        textSize = dp(13).toFloat()
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    /** [width] and [height] are those of the whole display. */
    fun show(marks: List<Mark>, width: Int, height: Int) {
        if (marks === this.marks) return
        this.marks = marks
        if (marks.isEmpty()) return hide()
        window.show(0, 0, width, height)
        invalidate()
    }

    fun hide() = window.hide()

    override fun onDraw(canvas: Canvas) {
        val high = dp(20).toFloat()
        val edge = dp(2).toFloat()
        for (mark in marks) {
            val number = mark.number.toString()
            val wide = digits.measureText(number) + dp(8)
            val left = mark.area.left.toFloat().coerceIn(0f, maxOf(0f, width - wide))
            val top = mark.area.top.toFloat().coerceIn(0f, maxOf(0f, height - high))
            canvas.drawRect(left, top, left + wide, top + high, ink)
            canvas.drawRect(left + edge, top + edge, left + wide - edge, top + high - edge, fill)
            canvas.drawText(number, left + wide / 2, top + high * 0.74f, digits)
        }
    }
}
