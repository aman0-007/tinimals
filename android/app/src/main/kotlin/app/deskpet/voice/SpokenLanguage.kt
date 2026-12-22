package app.deskpet.voice

import androidx.annotation.StringRes
import app.deskpet.R

/** What the user speaks. Hindi in Latin letters is understood in both. */
enum class SpokenLanguage(val tag: String, @param:StringRes val label: Int) {
    ENGLISH("en-IN", R.string.english),
    HINDI("hi-IN", R.string.hindi);

    fun next() = entries[(ordinal + 1) % entries.size]
}
