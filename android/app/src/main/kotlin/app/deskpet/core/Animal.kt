package app.deskpet.core

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import app.deskpet.R

/**
 * The animals to choose from. To add one, draw it with tools/make_animals.py
 * and add a line here; [id] is its folder in the assets.
 */
enum class Animal(
    val id: String,
    @param:StringRes val label: Int,
    /** Its face, for notifications. */
    @param:DrawableRes val icon: Int,
    /** What it answers to until the user changes it. */
    val names: String,
) {
    FOX("fox", R.string.fox, R.drawable.ic_fox, "hey fox, hey foxyy"),
    PANDA("panda", R.string.panda, R.drawable.ic_panda, "hey panda"),
    LION("lion", R.string.lion, R.drawable.ic_lion, "hey lion"),
    STORMY("stormy", R.string.stormy, R.drawable.ic_stormy, "hey stormy"),
    EMBER("ember", R.string.ember, R.drawable.ic_ember, "hey ember"),
    RUSTY("rusty", R.string.rusty, R.drawable.ic_rusty, "hey rusty"),
    GIZMO("gizmo", R.string.gizmo, R.drawable.ic_gizmo, "hey hooty, hey owl, hey gizmo"),
    TOCKY("tocky", R.string.tocky, R.drawable.ic_tocky, "hello turtle, hey turtle, hey tocky"),
    POCKETS("pockets", R.string.pockets, R.drawable.ic_pockets, "hey pockets"),
    BENNY("benny", R.string.benny, R.drawable.ic_benny, "hey benny"),
    CLOVER("clover", R.string.clover, R.drawable.ic_clover, "hey rabbit, hey bunny, hey clover"),
}
