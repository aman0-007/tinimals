package app.deskpet.pet

import android.content.Context
import android.view.View
import android.view.View.MeasureSpec
import android.widget.LinearLayout
import app.deskpet.R
import app.deskpet.core.Area
import app.deskpet.ui.CardDrawable
import app.deskpet.ui.button
import app.deskpet.ui.column
import app.deskpet.ui.dp
import app.deskpet.ui.text

/** A question from the pet, with a yes and a no to tap, or something it is about to do, with a stop. */
class AskView(context: Context, onAnswer: (Boolean) -> Unit) {
    private val question = context.text("", 14f, bold = true).apply {
        maxWidth = dp(MAX_WIDTH)
        maxLines = 8
        setPadding(dp(4), dp(2), dp(4), dp(8))
    }
    private val yes = context.button(R.string.yes) { onAnswer(true) }
    private val no = context.button(R.string.no) { onAnswer(false) }
    private val card = context.column {
        background = CardDrawable(context)
        setPadding(dp(12), dp(10), dp(12), dp(8))
        addView(question)
        addView(LinearLayout(context).apply {
            val half = LinearLayout.LayoutParams(0, dp(48), 1f)
            addView(yes, half)
            addView(no, LinearLayout.LayoutParams(half).apply { marginStart = dp(8) })
        })
    }
    private val window = OverlayWindow(context, card)

    /** Returns whether there is a question. */
    fun show(text: String?, pet: Area, screen: Area, canOnlyStop: Boolean = false): Boolean {
        if (text == null) {
            window.hide()
            return false
        }
        question.text = text
        yes.visibility = if (canOnlyStop) View.GONE else View.VISIBLE
        no.setText(if (canOnlyStop) R.string.dont_send else R.string.no)
        card.measure(
            MeasureSpec.makeMeasureSpec(screen.width, MeasureSpec.AT_MOST),
            MeasureSpec.makeMeasureSpec(screen.height, MeasureSpec.AT_MOST),
        )
        val width = maxOf(card.measuredWidth, card.dp(MIN_WIDTH))
        val x = (pet.left + pet.width / 2 - width / 2).coerceIn(screen.left, maxOf(screen.left, screen.right - width))
        window.show(x, maxOf(screen.top, pet.top - card.measuredHeight), width, card.measuredHeight)
        return true
    }

    fun hide() = window.hide()

    private companion object {
        const val MAX_WIDTH = 260
        const val MIN_WIDTH = 200
    }
}
