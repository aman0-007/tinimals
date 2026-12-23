package app.deskpet.hands

import app.deskpet.core.Touch
import java.util.concurrent.Executor

/** One part of what the user asked for. */
sealed interface Step {
    /** Something the pet does itself. [opens] is the app that comes to the front, if any. */
    class Do(val opens: String? = null, val name: String? = null, val act: () -> Unit) : Step
    class Use(val touch: Touch) : Step
    /** Searches in the app that is open. */
    class Find(val text: String) : Step
    /** Closes the app with this package name, or whichever is in front. */
    class Close(val app: String? = null, val name: String? = null) : Step
    /** Does something the user has to agree to first, without touching any app. */
    class Agree(val question: Question) : Step
    /** Finds its own way, looking at the screen after each move. */
    class Pursue(val pilot: Pilot) : Step
}

/** Given the reason of a failure, another way to do what the user wanted, or null. */
typealias Rescue = (reason: String) -> Step?

/**
 * Works through what was asked, one step after the other, and waits for a yes
 * before anything is sent. Call it from the main thread; [report] is called there.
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
        /** What is [about] to happen, such as "Sending to Mom", or null once it is not. */
        fun onQuestion(about: String?)
        fun onFailure(text: String)
        fun onNotAllowed()
        fun onSent()
        /** What is being done now, or null once everything is. */
        fun onStep(step: Step?)
    }

    private class Stopped : RuntimeException()
    private class Pending(val question: Question, val rest: List<Step>, val rescue: Rescue?, val needsHands: Boolean = true)

    private var pending: Pending? = null

    /** Goes up when the user says stop, so whatever is running gives up. */
    @Volatile
    private var round = 0

    /** Main thread only. */
    private var running = 0
    val isBusy get() = running > 0 || pending != null

    /**
     * Begins at once, or as soon as everything asked before is done. If a step
     * in another app fails, [rescue] may do all that is left.
     */
    fun start(steps: List<Step>, rescue: Rescue? = null) {
        forget()
        val first = steps.takeWhile { it is Step.Do && (running == 0 || it.opens == null) }.map { it as Step.Do }
        first.forEach { it.act() }
        val rest = steps.drop(first.size)
        (rest.firstOrNull() as? Step.Agree)?.takeIf { running == 0 }?.let {
            pending = Pending(it.question, rest.drop(1), rescue, needsHands = false)
            return report.onQuestion(it.question.about)
        }
        if (rest.isNotEmpty()) run(rest, first.lastOrNull()?.opens, rescue)
    }

    /** Returns false if nothing was asked. */
    fun answer(yes: Boolean): Boolean {
        val pending = pending ?: return false
        forget()
        if (!yes) return true
        if (pending.needsHands) run(pending.rest, null, pending.rescue, pending.question) else try {
            pending.question.act()
            report.onSent()
            if (pending.rest.isNotEmpty()) run(pending.rest, null, pending.rescue)
        } catch (e: CannotDo) {
            report.onFailure(e.message.orEmpty())
        }
        return true
    }

    fun stop() {
        round++
        forget()
    }

    /** Drops the question, but goes on with everything else. */
    fun forget() {
        if (pending == null) return
        pending = null
        report.onQuestion(null)
    }

    private fun run(steps: List<Step>, opened: String?, rescue: Rescue?, agreed: Question? = null) {
        val started = round
        if (running++ == 0) report.onStep(steps.firstOrNull())
        worker.execute {
            try {
                work(steps, opened, rescue, agreed, started)
            } catch (e: CannotDo) {
                tell(started) { report.onFailure(e.message.orEmpty()) }
            } catch (_: Stopped) {
                // The user knows.
            } finally {
                main.execute { if (--running == 0) report.onStep(null) }
            }
        }
    }

    private fun work(steps: List<Step>, opened: String?, rescue: Rescue?, agreed: Question?, started: Int) {
        current = started
        if (started != round) return
        val hands = hands(::pause) ?: return tell(started, report::onNotAllowed)
        hands.patience = if (rescue == null) Hands.LOOKING else Hands.HURRIED
        if (opened != null) hands.settle(opened)
        if (agreed != null) {
            agreed.act()
            if (agreed.isMessage) tell(started, report::onSent)
            if (steps.isNotEmpty()) hands.settle()
        }
        steps.forEachIndexed { i, step ->
            if (i > 0 && steps[i - 1] !is Step.Do) hands.settle()
            var left = steps.drop(i + 1)
            val question = try {
                carryOut(hands, step, started)
            } catch (e: CannotDo) {
                val other = if (e.isFinal || step !is Step.Use && step !is Step.Find) null else rescue?.invoke(e.message.orEmpty())
                left = emptyList()
                if (other == null) throw e
                carryOut(hands, other, started)?.also { left = listOf(other) } ?: return
            }
            if (question != null) return tell(started) {
                // Whoever finds its own way has not arrived yet.
                pending = Pending(question, if (step is Step.Pursue) listOf(step) + left else left, rescue)
                report.onQuestion(question.about)
            }
        }
    }

    private fun carryOut(hands: Hands, step: Step, started: Int): Question? {
        pause(0)
        tell(started) { report.onStep(step) }
        when (step) {
            is Step.Do -> {
                tell(started, step.act)
                if (step.opens != null) hands.settle(step.opens)
            }
            is Step.Find -> hands.find(step.text)
            is Step.Close -> hands.close(step.app, step.name)
            is Step.Agree -> return step.question
            is Step.Use -> return hands.perform(step.touch)
            is Step.Pursue -> return step.pilot.fly(hands) { carryOut(hands, it, started) }
        }
        return null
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
