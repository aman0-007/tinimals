package app.deskpet.hands

import app.deskpet.core.Area
import app.deskpet.core.Touch

/** One thing on the screen of whichever app is open. */
interface Element {
    /** What it shows, or how it describes itself. */
    val label: String
    /** Whether the [label] is written there, and no description of a picture or a hint. */
    val isText: Boolean
    /** Its name inside the app, such as "send", or empty. */
    val id: String
    val area: Area
    val parent: Element?
    val isClickable: Boolean
    val isEditable: Boolean
    val isPassword: Boolean
    val isFocused: Boolean
    val isScrollable: Boolean

    /** What was typed into it, without its hint. */
    val typed: String

    /** These return false if the app did not take it. */
    fun click(): Boolean
    fun write(text: String): Boolean
    fun enter(): Boolean
    fun hold(): Boolean
    fun edit(how: Touch.Edit): Boolean
    fun scroll(forward: Boolean): Boolean

    /** Swipes it away, such as an app from the recent ones. */
    fun dismiss(): Boolean

    /** Whether it is still where it was. */
    fun isStillThere(): Boolean
}

/** Everything visible in [app], a package name, from top to bottom. */
class Screen(val app: String, val elements: List<Element>) {
    /** The field that typing goes to. */
    val field: Element?
        get() = elements.filter { it.isEditable }.let { fields -> fields.firstOrNull { it.isFocused } ?: fields.lastOrNull() }

    val sendButton: Element? get() = elements.lastOrNull(::isSend)

    /** Where a search begins. */
    val searchButton: Element?
        get() = elements.firstOrNull { part ->
            "search" in part.id || SEARCH.any { part.label.startsWith(it, ignoreCase = true) }
        }

    /** The same number as long as nothing moves or changes. */
    fun traits() = elements.fold(app.hashCode()) { sum, it -> (sum * 31 + it.area.hashCode()) * 31 + it.label.hashCode() }

    fun named(id: String) = elements.firstOrNull { it.id == id }

    /** What a tap on [element] really presses. */
    fun target(element: Element): Element = generateSequence(element) { it.parent }.firstOrNull { it.isClickable } ?: element

    /** Everything with words on it that belongs to [element]. */
    fun inside(element: Element) = elements.filter { part -> generateSequence(part) { it.parent }.any { it === element } }

    fun isSend(element: Element) =
        element.isClickable && (element.id == "send" || element.label.trim().lowercase() in SEND)

    private companion object {
        val SEARCH = listOf("search", "ask meta ai or search")
        val SEND = setOf("send", "send message", "send now", "send sms", "send mms")
    }
}

/** The phone as the pet's hands see it. */
interface Phone {
    /** What is open now, or null while nothing can be read. */
    fun screen(): Screen?

    /** The package name of what is open, much quicker than the whole [screen]. */
    fun app(): String?
    fun press(key: Touch.Key)
    fun tap(x: Int, y: Int)
    fun hold(x: Int, y: Int)
    fun doubleTap(x: Int, y: Int)
    /** Two fingers that move apart to see things [closer], or together. */
    fun zoom(closer: Boolean)
    /** Returns false if the user has not allowed it. */
    fun brighten(isUp: Boolean): Boolean
    fun swipe(fromX: Int, fromY: Int, toX: Int, toY: Int)

    /** The screen as a JPEG, small unless it is [sharp], or null if the phone does not allow it. */
    fun photograph(sharp: Boolean = false): ByteArray?

    /** True for the moment that a page of the pet's own is in the way. */
    val isCovered: Boolean

    /** The size of the display. */
    val width: Int
    val height: Int
}
