package app.deskpet.pet

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.view.MotionEvent
import android.view.View.MeasureSpec
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.LinearLayout
import androidx.annotation.StringRes
import app.deskpet.R
import app.deskpet.camera.SnapActivity
import app.deskpet.core.Area
import app.deskpet.core.Brain
import app.deskpet.core.Music
import app.deskpet.ui.CardDrawable
import app.deskpet.ui.MainActivity
import app.deskpet.ui.QuickAddActivity
import app.deskpet.ui.dp
import app.deskpet.ui.link
import app.deskpet.ui.menuRow
import app.deskpet.voice.ListenActivity

/** The menu that opens when the pet is held. */
class PetMenu(private val context: Context, private val brain: Brain) {
    private var window: OverlayWindow? = null

    private enum class Page { MAIN, GAMES, FOCUS }

    fun open(pet: Area, screen: Area) = open(pet, screen, Page.MAIN)

    private fun open(pet: Area, screen: Area, page: Page) {
        close()
        brain.hold(true)
        val panel = panel {
            when (page) {
                Page.MAIN -> main { open(pet, screen, it) }
                Page.GAMES -> games()
                Page.FOCUS -> for (minutes in FOCUS) item(context.getString(R.string.focus_minutes, minutes)) { brain.startFocus(minutes) }
            }
        }
        panel.measure(
            MeasureSpec.makeMeasureSpec(screen.width, MeasureSpec.AT_MOST),
            MeasureSpec.makeMeasureSpec(screen.height, MeasureSpec.AT_MOST),
        )
        val width = panel.measuredWidth
        val height = panel.measuredHeight
        val x = (pet.left + pet.width / 2 - width / 2).coerceIn(screen.left, maxOf(screen.left, screen.right - width))
        val y = (pet.top - height).coerceIn(screen.top, maxOf(screen.top, screen.bottom - height))
        window = OverlayWindow(context, panel, WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH).also {
            it.show(x, y, width, height)
        }
    }

    fun close() {
        window?.hide() ?: return
        window = null
        brain.hold(false)
    }

    @SuppressLint("ClickableViewAccessibility") // Only notices touches elsewhere.
    private fun panel(items: LinearLayout.() -> Unit) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = CardDrawable(context)
        setPadding(dp(6), dp(6), dp(6), dp(6))
        setOnTouchListener { _, event ->
            (event.actionMasked == MotionEvent.ACTION_OUTSIDE).also { if (it) close() }
        }

        items()
    }

    private fun LinearLayout.item(label: String, action: () -> Unit) = addView(
        context.menuRow(label) {
            close()
            action()
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT),
    )

    private fun LinearLayout.item(@StringRes label: Int, action: () -> Unit) = item(context.getString(label), action)

    private fun LinearLayout.games() {
        item(R.string.flip_coin, brain::flipCoin)
        item(R.string.roll_die, brain::rollDie)
        item(R.string.play_hands, brain::playHands)
        item(R.string.guess_number, brain::guessNumber)
        item(R.string.tell_fortune, brain::tellFortune)
        if (brain.guest == null) item(R.string.invite, brain::invite) else item(R.string.send_home, brain::sendGuestHome)
    }

    private fun LinearLayout.main(show: (Page) -> Unit) {
        val status = brain.status()
        item(R.string.talk) { ListenActivity.open(context) }
        if (brain.inSession) item(R.string.stop_listening, brain::stopListening)
        else item(R.string.start_listening) { ListenActivity.open(context, session = true) }
        if (brain.guide.isOn) item(R.string.road_end) { brain.guide.end() }
        item(R.string.new_reminder) { launch(QuickAddActivity::class.java) }
        for (minutes in TIMERS) item(context.getString(R.string.timer_minutes, minutes)) { brain.startTimer(minutes) }
        if (status.isFocusing) item(R.string.stop_focus, brain::endFocus) else item(R.string.start_focus) { show(Page.FOCUS) }
        item(if (status.pomodoro == null) R.string.start_pomodoro else R.string.stop_pomodoro, brain::togglePomodoro)
        item(if (status.stopwatch) R.string.stop_stopwatch else R.string.start_stopwatch, brain::toggleStopwatch)
        addView(musicButtons(), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        item(R.string.take_photo) { SnapActivity.open(context, selfie = false) }
        item(R.string.take_selfie) { SnapActivity.open(context, selfie = true) }
        item(R.string.do_trick, brain::doTrick)
        item(R.string.games) { show(Page.GAMES) }
        item(if (brain.isFlashlightOn) R.string.flashlight_off else R.string.flashlight_on, brain::toggleFlashlight)
        item(if (status.sleeping) R.string.wake_up else R.string.sleep, brain::toggleSleep)
        item(R.string.peek, brain::peek)
        item(R.string.open_app) { launch(MainActivity::class.java) }
        item(R.string.hide) { brain.settings.enabled = false }
    }

    /** Stays open, because one may want to skip several songs. */
    private fun musicButtons() = LinearLayout(context).apply {
        fun button(sign: String, @StringRes label: Int, music: () -> Music) = addView(
            context.link(sign) { brain.play(music()) }.apply { contentDescription = context.getString(label) },
            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f),
        )
        button("\u23EE\uFE0E", R.string.previous_song) { Music.PREVIOUS }
        button("\u23EF\uFE0E", R.string.play_or_pause) { if (brain.hasMusic) Music.PAUSE else Music.PLAY }
        button("\u23ED\uFE0E", R.string.next_song) { Music.NEXT }
    }

    private fun launch(target: Class<*>) =
        context.startActivity(Intent(context, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    private companion object {
        val TIMERS = listOf(5, 10, 25)
        val FOCUS = listOf(15, 25, 45, 60, 90)
    }
}
