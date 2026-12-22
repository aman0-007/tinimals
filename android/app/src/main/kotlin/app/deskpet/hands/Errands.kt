package app.deskpet.hands

import app.deskpet.core.Touch
import java.util.concurrent.Executor

/** One part of what the user asked for. */
sealed interface Step {
    /** Something the pet does itself. [opens] is the app that comes to the front, if any. */
    class Do(val opens: String? = null, val act: () -> Unit) : Step
    class Use(val touch: Touch) : Step
    /** Closes the app with this package name, or whichever is in front. */
    class Close(val app: String? = null, val name: String? = null) : Step
}

/**
 * Works through what was asked, one step after the other, and waits for a yes
 * where one is needed. Call it from the main thread; [report] is called there.
 */
class Errands(
    /** Null while the user has not allowed it. */
    private val hands: (pause: (Long) -> Unit) -> Hands?,
    private val worker: Executor,
    private val main: Executor,
    private val report: Report,
    private val sleep: (Long) -> Unit = Thread::sleep,
) {
    interface Report {
        /** Null once there is nothing left to answer. */
        fun onQuestion(text: String?)
        fun onFailure(text: String)
        fun onNotAllowed()
        fun onSent()
    }

    private class Stopped : RuntimeException()
    private class Pending(val question: Question, val rest: List<Step>)

    private var pending: Pending? = null

    /** Goes up when the user says stop, so whatever is running gives up. */
    @Volatile
    private var round = 0

    fun start(steps: List<Step>) {
        forget()
        val first = steps.takeWhile { it is Step.Do }.map { it as Step.Do }
        first.forEach { it.act() }
        val rest = steps.drop(first.size)
        if (rest.isNotEmpty()) run(rest, first.lastOrNull()?.opens)
    }

    /** Returns false if nothing was asked. */
    fun answer(yes: Boolean): Boolean {
        val pending = pending ?: return false
        forget()
        if (yes) run(pending.rest, null, pending.question)
        return true
    }

    fun stop() {
        round++
        forget()
    }

    private fun forget() {
        if (pending == null) return
        pending = null
        report.onQuestion(null)
    }

    private fun run(steps: List<Step>, opened: String?, agreed: Question? = null) {
        val started = round
        worker.execute {
            try {
                work(steps, opened, agreed, started)
            } catch (e: CannotDo) {
                tell(started) { report.onFailure(e.message.orEmpty()) }
            } catch (_: Stopped) {
                // The user knows.
            }
        }
    }

    private fun work(steps: List<Step>, opened: String?, agreed: Question?, started: Int) {
        current = started
        if (started != round) return
        val hands = hands(::pause) ?: return tell(started, report::onNotAllowed)
        hands.settle(opened)
        if (agreed != null) {
            agreed.act()
            tell(started, report::onSent)
        }
        steps.forEachIndexed { i, step ->
            pause(0)
            when (step) {
                is Step.Do -> {
                    tell(started, step.act)
                    hands.settle(step.opens)
                }
                is Step.Close -> hands.close(step.app, step.name)
                is Step.Use -> hands.perform(step.touch)?.let { question ->
                    return tell(started) {
                        pending = Pending(question, steps.drop(i + 1))
                        report.onQuestion(question.text)
                    }
                }
            }
        }
    }

    /** The round being worked on; only the worker uses it. */
    private var current = 0

    private fun pause(millis: Long) {
        if (current != round) throw Stopped()
        if (millis > 0) sleep(millis)
        if (current != round) throw Stopped()
    }

    private fun tell(started: Int, act: () -> Unit) = main.execute { if (started == round) act() }
}
