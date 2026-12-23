package app.deskpet.pet

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.LayerDrawable
import android.hardware.input.InputManager
import android.util.TypedValue
import android.view.View.MeasureSpec
import android.widget.TextView
import app.deskpet.R
import app.deskpet.core.Area
import app.deskpet.core.Speech
import app.deskpet.ui.CardDrawable
import app.deskpet.ui.dp

/** The speech bubble and the running clock above the pet. */
class Bubble(context: Context, onTap: () -> Unit) {
    private val text = TextView(context).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        setTextColor(context.getColor(R.color.ink))
        maxWidth = dp(MAX_WIDTH)
        setOnClickListener { onTap() }
    }
    private val window = OverlayWindow(context, text)
    /** How opaque Android lets a window be that touches pass through. */
    val seeThrough = context.getSystemService(InputManager::class.java).maximumObscuringOpacityForTouch
    private var shown: Speech? = null
    private var picture: Bitmap? = null

    // Kept here, because the view goes on reporting its old size until the window has changed.
    private var width = 0
    private var height = 0

    /** Shows [speech] above [pet], or below it at the top of the [screen], with a [picture] beside it. */
    fun show(speech: Speech?, pet: Area, screen: Area, picture: Bitmap? = null) {
        if (speech == null) return hide()
        if (speech != shown || picture !== this.picture) {
            shown = speech
            setPicture(picture)
            setContent(speech)
        }
        val x = (pet.left + pet.width / 2 - width / 2).coerceIn(screen.left, maxOf(screen.left, screen.right - width))
        val above = pet.top - height
        val y = if (above >= screen.top) above else minOf(pet.bottom, screen.bottom - height)
        window.show(x, y, width, height)
    }

    fun hide() {
        shown = null
        window.hide()
    }

    /** On a dark square, because map apps draw their arrows in white. */
    private fun setPicture(picture: Bitmap?) {
        this.picture = picture
        val sign = picture?.let { LayerDrawable(arrayOf(ColorDrawable(text.context.getColor(R.color.ink)), BitmapDrawable(text.resources, it))) }
        text.setCompoundDrawablesRelativeWithIntrinsicBounds(sign, null, null, null)
        text.compoundDrawablePadding = text.dp(8)
    }

    private fun setContent(speech: Speech) {
        val tail = if (speech.isTicker) 0 else text.dp(TAIL)
        val (side, edge) = if (speech.isTicker) text.dp(8) to text.dp(5) else text.dp(12) to text.dp(9)
        text.background = CardDrawable(text.context, tail)
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (speech.isTicker) 13f else 14f)
        text.setPadding(side, edge, side, edge + tail)
        text.text = speech.text
        text.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED)
        width = text.measuredWidth
        height = text.measuredHeight
        window.setTouchable(!speech.isTicker, seeThrough)
    }

    private companion object {
        const val MAX_WIDTH = 230
        const val TAIL = 8
    }
}
