package app.deskpet.ui

import android.content.Context
import android.widget.LinearLayout
import app.deskpet.R

/** Lines of text, each with a cross to take it away. */
class RemovableList(context: Context, private val onRemove: (Int) -> Unit) : LinearLayout(context) {
    private var shown = emptyList<String>()

    init {
        orientation = VERTICAL
    }

    fun show(lines: List<String>) {
        if (lines == shown) return
        shown = lines
        removeAllViews()
        lines.forEachIndexed { index, line ->
            val remove = context.link("✕") { onRemove(index) }
            remove.contentDescription = context.getString(R.string.remove, line)
            addView(context.row(line, remove))
        }
    }
}
