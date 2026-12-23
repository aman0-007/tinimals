package app.deskpet.pet

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Choreographer
import android.view.WindowInsets
import android.view.WindowManager
import app.deskpet.camera.Photo
import app.deskpet.core.Area
import app.deskpet.core.Brain
import app.deskpet.voice.ListenActivity
import kotlin.math.roundToInt

/** Keeps the pet animated on the screen while shown. [clock] must match the screen's frame times. */
class PetOverlay(
    private val context: Context, private val brain: Brain, private val clock: () -> Long = System::nanoTime,
) : PetView.Gestures {
    private val view = PetView(context, brain.character, this)
    private val window = OverlayWindow(context, view)
    private val bubble = Bubble(context) { brain.dismiss() }
    private val coin = CoinView(context, brain.character.coin)
    private val print = PrintView(context, ::open)
    private val ask = AskView(context, brain::answer)
    private val marks = MarksView(context, bubble.seeThrough)
    private val sky = SkyView(context, bubble.seeThrough)
    private val menu = PetMenu(context, brain)
    private val handler = Handler(Looper.getMainLooper())
    private val choreographer = Choreographer.getInstance()
    private val stepper = Runnable { step() }
    private val frameStepper = Choreographer.FrameCallback(::step)
    private val refresh = { layout() }
    /** In nanoseconds of [clock]. */
    private var lastStep = 0L
    private var screen = Area(0, 0, 0, 0)
    private var scale = 0
    private var isShown = false

    fun show() {
        if (!isShown) {
            isShown = true
            brain.isVisible = true
            lastStep = clock()
            brain.addListener(refresh)
            brain.onPrint = { print.show(it, petArea(), scale, brain.picture.flipped, screen) }
        }
        layout()
    }

    fun hide() {
        if (!isShown) return
        isShown = false
        brain.removeListener(refresh)
        cancelStep()
        menu.close()
        bubble.hide()
        coin.hide()
        sky.hide()
        ask.hide()
        marks.hide()
        brain.onPrint = {}
        print.hide()
        window.hide()
        brain.isVisible = false
        brain.save()
    }

    /** Adapts to a new screen shape or pet size, then draws. */
    private fun layout() {
        val screen = usableScreen()
        if (view.character != brain.character) {
            view.character = brain.character
            coin.sheet = brain.character.coin
        }
        val scale = brain.settings.size.scale(context.resources.displayMetrics.density)
        if (screen != this.screen || scale != this.scale) {
            this.screen = screen
            this.scale = scale
            menu.close()
            brain.setScreen(screen, scale)
        }
        step()
    }

    private fun step(now: Long = clock()) {
        cancelStep()
        if (!isShown) return
        // A frame's time can lie just before a touch that was handled first.
        val seconds = (now - lastStep).coerceAtLeast(0) / 1e9f
        lastStep = maxOf(lastStep, now)
        brain.step(seconds)
        draw()
        scheduleStep(brain.picture.waitMillis)
    }

    /** Moves in time with the screen, and sleeps while the pet stays put. */
    private fun scheduleStep(waitMillis: Long) {
        if (waitMillis <= MOVING_MILLIS) {
            choreographer.postFrameCallback(frameStepper)
        } else {
            handler.postDelayed(stepper, waitMillis)
        }
    }

    private fun cancelStep() {
        handler.removeCallbacks(stepper)
        choreographer.removeFrameCallback(frameStepper)
    }

    private fun draw() {
        val pet = petArea()
        brain.character.cellAround(pet).run { window.show(left, top, width, height) }
        view.show(brain.picture.sprite, brain.picture.flipped, brain.picture.wears)
        val petAndCoin = coin.show(brain.picture, scale, pet, screen)
        val isAsking = ask.show(brain.question, pet, screen, canOnlyStop = brain.isSending)
        // One thing at a time above its head.
        val hasRoom = petAndCoin == pet && !isAsking
        val everything = sky.show(if (hasRoom) brain.picture.sky else -1, scale, petAndCoin, screen)
        if (isAsking) bubble.hide() else bubble.show(brain.speech, everything, screen)
        marks.show(brain.marks, screen.left + screen.right, screen.top + screen.bottom)
    }

    private fun open(photo: Photo) {
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(photo.uri, "image/jpeg")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(view)
        } catch (e: ActivityNotFoundException) {
            Log.w("Deskpet", "No app shows photos", e)
        }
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
        if (brain.isListening) brain.stopListening() else brain.poke()
    }

    override fun onDoubleTap() = ListenActivity.open(context)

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

    private companion object {
        /** The core asks for steps at least this often while the pet moves. */
        const val MOVING_MILLIS = 34L
    }
}
