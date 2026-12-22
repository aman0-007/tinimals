package app.deskpet

import android.app.Application
import android.content.Context
import app.deskpet.core.Brain

class DeskpetApp : Application() {
    val brain by lazy { Brain(this) }
}

val Context.brain: Brain get() = (applicationContext as DeskpetApp).brain
