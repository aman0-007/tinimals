package app.deskpet.ui

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import app.deskpet.R
import app.deskpet.core.Animal
import app.deskpet.core.Character

/** All animals in rows; a tap chooses one. */
@SuppressLint("ViewConstructor")
class AnimalPicker(context: Context, chosen: Animal, private val onChoose: (Animal) -> Unit) : LinearLayout(context) {
    private val tiles = Animal.entries.associateWith(::tile)

    init {
        orientation = VERTICAL
        for (some in tiles.values.chunked(IN_A_ROW)) {
            val row = LinearLayout(context)
            for (tile in some) row.addView(tile, LayoutParams(0, WRAP_CONTENT, 1f))
            addView(row, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        mark(chosen)
    }

    private fun tile(animal: Animal) = context.column {
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(4), dp(8), dp(4), dp(8))
        val character = Character(context.assets, animal.id)
        addView(PetPortrait(context, character, PetPortrait.SITTING), LayoutParams(dp(72), dp(60)))
        addView(context.text(context.getString(animal.label), 13f, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, 0)
        })
        contentDescription = context.getString(animal.label)
        setOnClickListener {
            mark(animal)
            onChoose(animal)
        }
    }

    private companion object {
        const val IN_A_ROW = 3
    }

    private fun mark(chosen: Animal) {
        for ((animal, tile) in tiles) {
            tile.isSelected = animal == chosen
            tile.background = if (tile.isSelected) CardDrawable(context, fill = context.getColor(R.color.accent)) else null
        }
    }
}
