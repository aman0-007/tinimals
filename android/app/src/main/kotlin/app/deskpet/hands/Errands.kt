package app.deskpet.hands

import app.deskpet.core.Touch
import java.util.concurrent.CompletableFuture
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
    /**
     * Something the pet does itself that takes a while, such as "take a photo".
     * [begin] gets what to call at the end, with the reason if it failed. If that
     * never happens, [trouble] says so.
     */
    class Wait(val name: String, val trouble: String, val begin: (onEnd: (String?) -> Unit) -> Unit) : Step
    /** Does something the user has to agree to first, without touching any app. */
    class Agree(val question: Question) : Step
    /** Finds its own way, looking at the screen after each move. */
    class Pursue(val pilot: Pilot) : Step
}

/** Whether it happens in another app, for which the pet needs its hands. */
private val Step.isElsewhere get() = this is Step.Use || this is Step.Find || this is Step.Close || this is Step.Pursue

/** What it does in a few English words for Gemini, or null if that does not matter for the rest. */
val Step.inWords: String?
    get() = when (this) {
        is Step.Do -> name?.let { "open $it" }
        is Step.Wait -> name
        is Step.Use -> if (touch is Touch.SendPhoto) "send the photo to ${touch.person}" else "$touch"
        is Step.Find -> "search for $text"
        is Step.Close -> "close ${name ?: "the app"}"
        is Step.Agree, is Step.Pursue -> null
    }

/** Whether doing it again would be a second photo, message or reminder, and not just another look. */
val Step.isOnce
    get() = when (this) {
        is Step.Wait -> true
        is Step.Do -> opens == null && name == null
        is Step.Use -> touch is Touch.SendPhoto || touch == Touch.Send || touch == Touch.Press(Touch.Key.SCREENSHOT)
        else -> false
    }

/** Given the reason of a failure and the steps that were [done] before, another way to do the rest, or null. */
typealias Rescue = (reason: String, done: List<Step>) -> Step?

/** All that was asked for in one go, to know how far it is. */
private class Trip(private val steps: List<Step>, private val rescue: Rescue?) {
    val hasRescue get() = rescue != null

    /** Another way to do the rest, if [left] steps and the one that failed are not done. */
    fun detour(reason: String, left: Int) = rescue?.invoke(reason, steps.dropLast(left + 1))

    /** While [left] steps follow after this one. */
    fun progress(left: Int) = Progress.of(steps.size - left, steps.size)
}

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
        /** What is being done now, and how far it is if there are several steps, or null once everything is done. */
        fun onStep(step: Step?, progress: Progress?)
    }

    private class Stopped : RuntimeException()
    private class Pending(val question: Question, val rest: List<Step>, val trip: Trip, val needsHands: Boolean = true)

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
        val trip = Trip(steps, rescue)
        (rest.firstOrNull() as? Step.Agree)?.takeIf { running == 0 }?.let {
            pending = Pending(it.question, rest.drop(1), trip, needsHands = false)
            return report.onQuestion(it.question.about)
        }
        if (rest.isNotEmpty()) run(rest, first.lastOrNull()?.opens, trip)
    }

    /** Returns false if nothing was asked. */
    fun answer(yes: Boolean): Boolean {
        val pending = pending ?: return false
        forget()
        if (!yes) return true
        if (pending.needsHands) run(pending.rest, null, pending.trip, pending.question) else try {
            pending.question.act()
            report.onSent()
            if (pending.rest.isNotEmpty()) run(pending.rest, null, pending.trip)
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

    private fun run(steps: List<Step>, opened: String?, trip: Trip, agreed: Question? = null) {
        val started = round
        if (running++ == 0) steps.firstOrNull()?.let { show(it, trip.progress(steps.size - 1)) }
        worker.execute {
            try {
                work(steps, opened, trip, agreed, started)
            } catch (e: CannotDo) {
                tell(started) { report.onFailure(e.message.orEmpty()) }
            } catch (_: Stopped) {
                // The user knows.
            } finally {
                main.execute { if (--running == 0) report.onStep(null, null) }
            }
        }
    }

    private fun work(steps: List<Step>, opened: String?, trip: Trip, agreed: Question?, started: Int) {
        current = started
        if (started != round) return
        val hands = hands(::pause)
        // Better before the first step than in the middle.
        if (hands == null && (agreed != null || steps.any { it.isElsewhere })) return tell(started, report::onNotAllowed)
        hands?.patience = if (trip.hasRescue) Hands.HURRIED else Hands.LOOKING
        if (opened != null) hands?.settle(opened)
        if (agreed != null) {
            agreed.act()
            if (agreed.isMessage) tell(started, report::onSent)
            if (steps.isNotEmpty()) hands?.settle()
        }
        steps.forEachIndexed { i, step ->
            if (i > 0 && steps[i - 1] !is Step.Do) hands?.settle()
            var left = steps.drop(i + 1)
            val question = try {
                carryOut(hands, step, started, trip.progress(left.size))
            } catch (e: CannotDo) {
                val other = if (e.isFinal || step !is Step.Use && step !is Step.Find) null else trip.detour(e.message.orEmpty(), left.size)
                val progress = trip.progress(left.size)
                left = emptyList()
                if (other == null) throw e
                carryOut(hands, other, started, progress)?.also { left = listOf(other) } ?: return
            }
            if (question != null) return tell(started) {
                // Whoever finds its own way has not arrived yet.
                pending = Pending(question, if (step is Step.Pursue) listOf(step) + left else left, trip)
                report.onQuestion(question.about)
            }
        }
    }

    /** A single photo needs no words, as the pet counts down for it. */
    private fun show(step: Step, progress: Progress?) = report.onStep(step.takeUnless { it is Step.Wait && progress == null }, progress)

    /** Only a step in another app needs [hands]. */
    private fun carryOut(hands: Hands?, step: Step, started: Int, progress: Progress?): Question? {
        pause(0)
        tell(started) { show(step, progress) }
        when (step) {
            is Step.Do -> {
                tell(started, step.act)
                if (step.opens != null) hands?.settle(step.opens)
            }
            is Step.Wait -> waitFor(step, started)
            is Step.Find -> hands!!.find(step.text)
            is Step.Close -> hands!!.close(step.app, step.name)
            is Step.Agree -> return step.question
            is Step.Use -> return hands!!.perform(step.touch)
            is Step.Pursue -> {
                val pilot = step.pilot
                return pilot.fly(hands!!, { tell(started) { show(step, pilot.progress ?: progress) } }) { carryOut(hands, it, started, pilot.progress ?: progress) }
            }
        }
        return null
    }

    private fun waitFor(step: Step.Wait, started: Int) {
        val end = CompletableFuture<String>()
        tell(started) { step.begin { end.complete(it.orEmpty()) } }
        var left = LONGEST_WAIT
        while (!end.isDone) {
            if (left <= 0) throw CannotDo(step.trouble)
            pause(LOOK_AGAIN)
            left -= LOOK_AGAIN
        }
        end.get().ifEmpty { null }?.let { throw CannotDo(it) }
    }

    /** The round being worked on; only the worker uses it. */
    private var current = 0

    private fun pause(millis: Long) {
        if (current != round) throw Stopped()
        if (millis > 0) sleep(millis)
        if (current != round) throw Stopped()
    }

    private fun tell(started: Int, act: () -> Unit) = main.execute { if (started == round) act() }

    private companion object {
        /** The user may have to allow the camera first. */
        const val LONGEST_WAIT = 30_000L
        const val LOOK_AGAIN = 100L
    }
}
