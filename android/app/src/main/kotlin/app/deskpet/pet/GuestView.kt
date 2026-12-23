package app.deskpet.pet

import android.content.Context
import app.deskpet.core.Area
import app.deskpet.core.Brain
import app.deskpet.core.Character
import app.deskpet.core.Picture
import kotlin.math.roundToInt

/** The other pet that comes by. It says hello when tapped, and goes home when pushed. */
class GuestView(private val context: Context, private val brain: Brain) : PetView.Gestures {
    private var view: PetView? = null
    private var window: OverlayWindow? = null

    fun show(guest: Character?, picture: Picture, scale: Int) {
        if (guest == null || picture.guest < 0) return hide()
        if (view?.character != guest) {
            hide()
            view = PetView(context, guest, this).also { window = OverlayWindow(context, it) }
        }
        val at = Area(picture.guestLeft.roundToInt(), picture.guestTop.roundToInt(), guest.width * scale, guest.height * scale)
        guest.cellAround(at).run { window?.show(left, top, width, height) }
        view?.show(picture.guest, picture.guestFlipped, picture.wears.copy(lamp = 0, headset = false))
    }

    fun hide() {
        window?.hide()
        window = null
        view = null
    }

    override fun onTap() = brain.pokeGuest()
    override fun onDoubleTap() = Unit
    override fun onHold() = brain.sendGuestHome()
    override fun onGrab(x: Float, y: Float) = brain.sendGuestHome()
    override fun onDrag(x: Float, y: Float) = Unit
    override fun onRelease(vx: Float, vy: Float) = Unit
}
