package app.deskpet.hands

import android.content.Context
import app.deskpet.R
import app.deskpet.core.Touch
import org.json.JSONArray
import org.json.JSONObject

/** One step towards a goal: [act] is a word of pilot.txt, [at] the number of a thing in the [Sight]. */
data class Move(val act: String, val at: Int = 0, val text: String = "")

/** The step being done, counted from one, and how many there are. */
data class Progress(val part: Int, val parts: Int) {
    companion object {
        /** Null for a single step, or numbers that make no sense. */
        fun of(part: Int, parts: Int) = if (parts in 2..MOST && part in 1..parts) Progress(part, parts) else null

        private const val MOST = 20
    }
}

/** The next [moves], the [plan] behind them, and how far that has come. */
class Course(val moves: List<Move>, val plan: String = "", val progress: Progress? = null)

/** What decides on the next [Move]s. Waits for the internet. */
fun interface Mind {
    /** What to do in a row. [picture] is a JPEG of the screen, if it was asked for. */
    fun next(situation: JSONObject, picture: ByteArray?): Course
}

/** How it ended, and whether [text] is a question to the user. */
class Outcome(val text: String, val isQuestion: Boolean)

/**
 * Works towards something that no single command does: looks at the screen,
 * lets [mind] choose a step, does it, and looks again. Everything still goes
 * through [Hands], so it can neither pay nor send unseen.
 */
class Pilot(
    private val context: Context,
    /** The user's own words. Only these allow what cannot be undone. */
    private val goal: String,
    /** More for the mind to know: "task", "earlier" and "reply_in". */
    private val briefing: JSONObject,
    private val mind: Mind,
    /** What a command in the pet's own words does, or nothing if it knows none such. */
    private val understand: (String) -> List<Step>,
    private val onEnd: (Outcome) -> Unit,
) {
    private val steps = mutableListOf<String>()
    /** What the owner has let happen, with the words that were typed for it. */
    private val agreed = mutableSetOf<Pair<String, String>>()
    private var typed = ""
    private var turns = 0

    /** The end, if what the owner agreed to was all that was left. */
    private var promised: Move? = null
    private var last: Pair<List<Move>, String>? = null
    private var repeats = 0
    private var picture: ByteArray? = null
    private var plan = ""

    /** How far it is, as far as the mind has told. */
    var progress: Progress? = null
        private set

    /** What must not happen a second time. */
    private val once = mutableSetOf<String>()
    /** How often each step was tried. */
    private val tries = mutableMapOf<String, Int>()
    private val wantsMany = MANY.containsMatchIn(goal)

    /** Goes on after steps that are [done] already, in the pet's own words, and maybe the [trouble] with the next. */
    fun resume(done: List<String>, trouble: String? = null) {
        done.forEach {
            steps += "$it: $ONCE_ONLY"
            once += it.lowercase()
        }
        trouble?.let { steps += "tried the next part with fixed rules, which failed: $it" }
    }

    /**
     * Goes on until it is done, or returns a question that the user may want to
     * stop first. Call it again after that. [carryOut] does a step of another kind.
     * [onProgress] is told when there is some.
     */
    fun fly(hands: Hands, onProgress: () -> Unit = {}, carryOut: (Step) -> Question?): Question? {
        promised?.let { return end(it) }
        while (turns++ < MOST_TURNS) {
            val screen = hands.glance()
            val sight = screen?.let { Sight(it, hands.phone.width, hands.phone.height) }
            val course = mind.next(situation(hands, screen, sight), picture)
            val moves = course.moves.ifEmpty { listOf(Move("wait")) }
            plan = course.plan
            // Going back would only confuse the user.
            course.progress?.takeIf { it.part >= (progress?.part ?: 0) }?.let { progress = it }
            onProgress()
            picture = null
            repeats = if (last == moves to sight?.text.orEmpty()) repeats + 1 else 0
            last = moves to sight?.text.orEmpty()
            if (repeats >= MOST_REPEATS) break
            for ((i, move) in moves.withIndex()) {
                if (move.act in ENDS) {
                    // It was promised before the last step was seen to work.
                    if (i > 0 && !hasWorked(hands, sight, moves[i - 1])) break
                    return end(move)
                }
                val name = sight?.things?.getOrNull(move.at - 1)?.let { screen.inside(it).firstOrNull { part -> part.label.isNotBlank() }?.label }
                val step = listOfNotNull(move.act, name?.let { "\"${it.take(SHORT)}\"" }, move.text.ifEmpty { null }).joinToString(" ")
                try {
                    // The screen may look different each time, as with a clock on it.
                    if (move.act !in PATIENT && !wantsMany && tries.merge(step, 1, Int::plus)!! > MOST_TRIES) {
                        throw CannotDo("you did that $MOST_TRIES times already and it does not help, find another way")
                    }
                    val question = make(move, hands, screen, sight, carryOut)
                    if (question != null) {
                        if (!agreed.add(question.about to typed)) throw CannotDo("that was done already, do not do it again")
                        // It only goes on from here once that has happened.
                        steps += "$step: done, the owner agreed" + if (question.isMessage) ". The message is sent" else ""
                        promised = moves.getOrNull(i + 1)?.takeIf { it.act == "done" }
                        return question
                    }
                    steps += if (move.act == "command" && move.text.lowercase() in once) "$step: $ONCE_ONLY" else step
                } catch (e: CannotDo) {
                    if (e.isFinal) throw e
                    steps += "$step: failed, ${e.message}"
                    break
                }
                if (move.act != "see" && move.act != "wait") hands.settle()
            }
        }
        return end(Move("fail", text = context.getString(R.string.pilot_stuck)))
    }

    /** Whether the screen shows that [move] did something; what is said and played cannot be seen. */
    private fun hasWorked(hands: Hands, before: Sight?, move: Move): Boolean {
        if (move.act == "command") return true
        val now = hands.glance() ?: return false
        return Sight(now, hands.phone.width, hands.phone.height).text != before?.text
    }

    private fun end(move: Move): Question? {
        onEnd(Outcome(move.text.ifBlank { context.getString(if (move.act == "fail") R.string.pilot_stuck else R.string.done) }, move.act == "ask"))
        return null
    }

    private fun situation(hands: Hands, screen: Screen?, sight: Sight?) = JSONObject(briefing.toString())
        .put("goal", goal)
        .put("app", screen?.let { hands.nameOf(it.app) }.orEmpty())
        .put("screen", sight?.text?.ifEmpty { null } ?: "(no words here, use see)")
        .put("steps", JSONArray(steps.takeLast(MOST_STEPS)))
        .apply { if (plan.isNotEmpty()) put("plan", plan) }

    private fun make(move: Move, hands: Hands, screen: Screen?, sight: Sight?, carryOut: (Step) -> Question?): Question? {
        val thing = sight?.things?.getOrNull(move.at - 1)
        fun needed(): Element {
            val found = thing ?: throw CannotDo("there is no thing ${move.at}")
            if (!found.isStillThere()) throw CannotDo("the screen changed meanwhile")
            return found
        }
        when (move.act) {
            "tap" -> return hands.press(screen!!, needed(), goal)
            "hold" -> return hands.hold(screen!!, needed(), goal)
            "point" -> return point(move.text, hands, goal)
            "type" -> {
                hands.type(move.text, fresh = true, into = needed().takeIf { it.isEditable })
                typed = move.text
            }
            "enter" -> return carryOut(Step.Use(Touch.Enter))
            "send" -> return carryOut(Step.Use(Touch.Send))
            "back" -> hands.back()
            "wait" -> hands.rest()
            "see" -> picture = hands.picture() ?: throw CannotDo("no picture could be taken")
            in WAYS -> {
                val way = WAYS.getValue(move.act)
                val isForward = way == Touch.Toward.DOWN || way == Touch.Toward.LEFT
                if (thing?.isScrollable != true || !thing.scroll(isForward)) hands.swipe(way)
            }
            "command" -> {
                if (Safety.isUnasked(move.text, goal)) throw CannotDo("the owner did not ask for that")
                val known = understand(move.text).ifEmpty { throw CannotDo("no such command") }
                val names = known.filter { it.isOnce }.map { (it.inWords ?: move.text).lowercase() }
                if (!wantsMany && names.any { it in once }) throw CannotDo("$ONCE_ONLY. Go on with what is still missing")
                known.forEachIndexed { i, step ->
                    if (i > 0) hands.settle()
                    carryOut(step)?.let { return it }
                }
                if (names.isNotEmpty()) once += names + move.text.lowercase()
            }
            else -> throw CannotDo("no such act")
        }
        return null
    }

    private fun point(spot: String, hands: Hands, goal: String): Question? {
        val (x, y) = spot.split(',').mapNotNull { it.trim().toFloatOrNull()?.takeIf { part -> part in 0f..100f } }.takeIf { it.size == 2 }
            ?: throw CannotDo("write it like 50,30")
        return hands.point((x * hands.phone.width / 100).toInt(), (y * hands.phone.height / 100).toInt(), goal)
    }

    private companion object {
        val ENDS = setOf("done", "ask", "fail")
        /** To see what is on the right, a finger moves to the left. */
        val WAYS = mapOf("down" to Touch.Toward.DOWN, "up" to Touch.Toward.UP, "left" to Touch.Toward.RIGHT, "right" to Touch.Toward.LEFT)
        /** Moves that make sense any number of times. */
        val PATIENT = setOf("down", "up", "left", "right", "wait", "back", "see")
        /** Whether the user may want the same thing several times. */
        val MANY = Regex("""\b(\d|two|three|four|five|six|seven|eight|nine|ten|twice|times|again|another|several|many|few|all|every|each|dono|teen|chaar|sab|sabhi)\b""", RegexOption.IGNORE_CASE)
        const val ONCE_ONLY = "done and finished, do not do it again"
        const val MOST_TRIES = 3
        const val MOST_TURNS = 40
        const val MOST_REPEATS = 2
        const val MOST_STEPS = 25
        const val SHORT = 40
    }
}
