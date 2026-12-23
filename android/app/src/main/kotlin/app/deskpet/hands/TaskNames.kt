package app.deskpet.hands

import android.content.Context
import androidx.annotation.StringRes
import app.deskpet.R
import app.deskpet.core.Touch

/** Says in a few words what the pet is busy with. */
class TaskNames(private val context: Context) {
    fun of(step: Step, progress: Progress?): String =
        if (progress == null) of(step) else context.getString(R.string.task_part, progress.part, progress.parts, of(step))

    private fun of(step: Step): String = when (step) {
        is Step.Do -> step.name?.let { text(R.string.task_open, it) } ?: text(R.string.task)
        is Step.Wait -> text(R.string.task_photo)
        is Step.Find -> text(R.string.task_find, step.text)
        is Step.Close -> step.name?.let { text(R.string.task_close, it) } ?: text(R.string.task_close_this)
        is Step.Agree -> text(R.string.task_send)
        is Step.Pursue -> text(R.string.task_look)
        is Step.Use -> of(step.touch)
    }

    private fun of(touch: Touch): String = when (touch) {
        is Touch.OpenChat -> text(R.string.task_chat, touch.person)
        is Touch.SendPhoto -> text(R.string.task_send_photo, touch.person)
        is Touch.Type, is Touch.Replace -> text(R.string.task_write)
        is Touch.Scroll -> text(R.string.task_scroll)
        is Touch.Tap -> text(R.string.task_tap, touch.name)
        is Touch.DoubleTap -> text(R.string.task_tap, touch.name)
        is Touch.Hold -> text(R.string.task_tap, touch.name)
        Touch.ReadLast, Touch.ReadScreen, Touch.NameApp -> text(R.string.task_read)
        Touch.Send -> text(R.string.task_send)
        else -> text(R.string.task)
    }

    private fun text(@StringRes id: Int, vararg values: String): String =
        context.getString(id, *values.map { if (it.length > LONGEST) it.take(LONGEST).trim() + "…" else it }.toTypedArray())

    private companion object {
        const val LONGEST = 18
    }
}
