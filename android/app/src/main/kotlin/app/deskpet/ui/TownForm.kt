package app.deskpet.ui

import android.content.Context
import android.widget.LinearLayout
import app.deskpet.R
import app.deskpet.core.Brain

/** Asks where to look at the weather. */
class TownForm(context: Context, private val brain: Brain) : LinearLayout(context) {
    private val town = context.field(brain.settings.place?.name.orEmpty(), context.getString(R.string.town), ::save)
    private val note = context.text(context.getString(R.string.town_help), 13f, R.color.muted)

    init {
        orientation = VERTICAL
        addView(context.text(context.getString(R.string.town)))
        addView(context.fieldRow(town, ::save))
        addView(note)
    }

    private fun save() {
        note.setText(R.string.town_looking)
        brain.setTown(town.text.toString()) { answer ->
            val place = answer.getOrElse { return@setTown note.setText(R.string.need_weather_internet) }
            note.text = when {
                place != null -> context.getString(R.string.town_saved, place.name).also { town.setText(place.name) }
                town.text.isBlank() -> context.getString(R.string.town_help)
                else -> context.getString(R.string.town_unknown)
            }
        }
    }
}
