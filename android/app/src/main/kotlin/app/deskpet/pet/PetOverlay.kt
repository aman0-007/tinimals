package app.deskpet.pet

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.WindowInsets
import android.view.WindowManager
import app.deskpet.core.Area
import app.deskpet.core.Brain
import kotlin.math.roundToInt

/** Keeps the pet animated on the screen while shown. */
class PetOverlay(private val context: Context, private val brain: Brain) : PetView.Gestures {
    private val view = PetView(context, brain.character, this)
    private val window = OverlayWindow(context, view)
    private val bubble = Bubble(context) { brain.dismiss() }
    private val menu = PetMenu(context, brain)
    private val handler = Handler(Looper.getMainLooper())
    private val stepper = Runnable { step() }
    private val refresh = { layout() }
    private var lastStep = 0L
    private var screen = Area(0, 0, 0, 0)
    private var scale = 0
    private var isShown = false

    fun show() {
        if (!isShown) {
            isShown = true
            brain.isVisible = true
            lastStep = SystemClock.uptimeMillis()
            brain.addListener(refresh)
        }
        layout()
    }

    fun hide() {
        if (!isShown) return
        isShown = false
        brain.removeListener(refresh)
        handler.removeCallbacks(stepper)
        menu.close()
        bubble.hide()
        window.hide()
        brain.isVisible = false
        brain.save()
    }

    /** Adapts to a new screen shape or pet size, then draws. */
    private fun layout() {
        val screen = usableScreen()
        val scale = brain.settings.size.scale(context.resources.displayMetrics.density)
        if (screen != this.screen || scale != this.scale) {
            this.screen = screen
            this.scale = scale
            menu.close()
            brain.setScreen(screen, scale)
        }
        step()
    }

    private fun step() {
        handler.removeCallbacks(stepper)
        if (!isShown) return
        val now = SystemClock.uptimeMillis()
        val seconds = (now - lastStep) / 1000f
        lastStep = now
        brain.step(seconds)
        draw()
        handler.postDelayed(stepper, brain.picture.waitMillis)
    }

    private fun draw() {
        val pet = petArea()
        window.show(pet.left, pet.top, pet.width, pet.height)
        view.show(brain.picture.sprite, brain.picture.flipped)
        bubble.show(brain.speech, pet, screen)
    }

    private fun petArea() = Area(
        brain.picture.left.roundToInt(), brain.picture.top.roundToInt(),
        brain.character.width * scale, brain.character.height * scale,
    )

    /** The screen without the status and navigation bars. */
    private fun usableScreen(): Area {
        val metrics = context.getSystemService(WindowManager::class.java).maximumWindowMetrics
        val bars = metrics.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
        )
        val all = metrics.bounds
        return Area(
            all.left + bars.left, all.top + bars.top,
            all.width() - bars.left - bars.right, all.height() - bars.top - bars.bottom,
        )
    }

    override fun onTap() {
        menu.close()
        brain.poke()
    }

    override fun onHold() = menu.open(petArea(), screen)

    override fun onGrab(x: Float, y: Float) {
        menu.close()
        brain.grab(x, y)
        step()
    }

    override fun onDrag(x: Float, y: Float) {
        brain.drag(x, y)
        step()
    }

    override fun onRelease(vx: Float, vy: Float) {
        brain.release(vx, vy)
        step()
    }
}
