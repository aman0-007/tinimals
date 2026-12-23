package app.deskpet.hands

import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.StringRes
import app.deskpet.R
import app.deskpet.camera.Album
import app.deskpet.core.Area
import app.deskpet.core.Engine
import app.deskpet.core.Touch

/** Why something was not done, in words for the user. If it [isFinal], no other way may be tried. */
class CannotDo(message: String, val isFinal: Boolean = false) : Exception(message)

/** What is about to happen by [act], such as "Sending to Mom", unless the user stops it. */
class Question(val about: String, val isMessage: Boolean = true, val act: () -> Unit)

/** A numbered thing that can be tapped. */
class Mark(val number: Int, val area: Area)

/**
 * Does single things in the app that is open, the way a finger would. Every
 * tap goes through [press], which asks before anything is sent.
 *
 * All calls may take a while, so they belong on a background thread.
 */
class Hands(
    private val context: Context,
    val phone: Phone,
    /** Waits for some milliseconds, or throws if the user has said stop. */
    private val pause: (Long) -> Unit,
    /** Shows numbers over the screen; an empty list removes them. */
    private val mark: (List<Mark>) -> Unit,
    /** Reads something out. */
    private val read: (String) -> Unit,
    private val album: Album = Album(context),
) {
    private val chats = Chats(context, this)
    private var marked = emptyList<Element>()
    private var lastTyped = ""

    /** What the screen was like when it was last looked at, to see that it changes. */
    private var seen = 0

    /** Shorter if somebody else knows what to do once the pet does not find something. */
    var patience = LOOKING

    /** Returns a question if the user may want to stop it first. */
    fun perform(touch: Touch): Question? {
        uncover()
        val before = marked
        if (before.isNotEmpty()) showMarks(emptyList())
        when (touch) {
            is Touch.Scroll -> scroll(touch)
            is Touch.Press -> press(touch.key)
            is Touch.Tap -> return tap(touch.name, before)
            is Touch.DoubleTap -> return tap(touch.name, before) { it.middle(phone::doubleTap) }
            is Touch.Hold -> return tap(touch.name, before) { if (!it.hold()) it.middle(phone::hold) }
            is Touch.Zoom -> phone.zoom(touch.closer)
            is Touch.Change -> if (!fieldOf(lookForField()).edit(touch.how)) cannot(R.string.cannot_edit)
            Touch.Numbers -> showMarks(tappable(look()))
            is Touch.Type -> type(touch.text)
            is Touch.Replace -> replace(touch.old, touch.new)
            is Touch.Erase -> erase(touch.all)
            Touch.Enter -> return enter()
            Touch.Send -> return askToSend(look())
            is Touch.OpenChat -> chats.open(touch.person)
            is Touch.SendPhoto -> return sendPhoto(touch.person)
            Touch.ReadLast -> read(chats.lastMessage(look()))
            Touch.ReadScreen -> readScreen(look())
            Touch.NameApp -> read(context.getString(R.string.this_is, nameOf(look().app)))
        }
        return null
    }

    /** Waits until [app] is in front, and then until the page has changed and stands still, but not for long. */
    fun settle(app: String? = null) {
        if (app != null) until(OPENING) { it.app == app }
        var before = 0
        var waited = 0L
        while (waited < SLOWEST) {
            pause(LOOK_AGAIN)
            waited += LOOK_AGAIN
            val now = phone.screen()?.traits() ?: continue
            // Whatever was done may have changed nothing.
            if (now == before && (now != seen || waited >= UNCHANGED)) break
            before = now
        }
        seen = before
    }

    /** What is on the screen, unless it is none of the pet's business. */
    fun look(): Screen {
        val screen = until(patience) { it.elements.isNotEmpty() } ?: cannot(R.string.cannot_see)
        if (Safety.isPrivateApp(screen.app, nameOf(screen.app))) refuse(R.string.private_app)
        if (Safety.asksForSecret(screen)) refuse(R.string.private_screen)
        seen = screen.traits()
        return screen
    }

    /** [look], or null if there is nothing to read. */
    fun glance(): Screen? = try {
        look()
    } catch (e: CannotDo) {
        if (e.isFinal) throw e
        null
    }

    /** A photo of the screen, unless that is none of the pet's business. */
    fun picture(): ByteArray? {
        glance()
        return phone.photograph()
    }

    /** Gives a page time to load. */
    fun rest() = pause(LOADING)

    /** Waits until the user's app is in front again, which back and home would miss. */
    private fun uncover() {
        while (phone.isCovered) pause(LOOK_AGAIN)
    }

    /** The first screen that is [right], or null if none comes in time. */
    fun until(millis: Long, right: (Screen) -> Boolean): Screen? {
        var left = millis
        while (true) {
            phone.screen()?.takeIf(right)?.let { return it }
            if (left <= 0) return null
            // Nothing is lost while the pet is in its own way.
            if (!phone.isCovered) left -= LOOK_AGAIN
            pause(LOOK_AGAIN)
        }
    }

    /** Closes [app], a package that the user calls [name], or whatever is in front. */
    fun close(app: String?, name: String?) {
        uncover()
        val front = phone.screen()?.app
        val closing = app ?: front?.takeIf { context.packageManager.getLaunchIntentForPackage(it) != null } ?: cannot(R.string.no_app_open)
        val called = name ?: nameOf(closing)
        phone.press(Touch.Key.RECENTS)
        pause(SETTLE)
        val card = until(patience) { cardOf(it, called) != null }?.let { cardOf(it, called) }
        val isGone = card != null && dismiss(card, called)
        // Back to where the user was, unless that was just closed.
        phone.press(if (front == closing) Touch.Key.HOME else Touch.Key.BACK)
        pause(SETTLE)
        if (isGone) return
        cannot(if (card == null && front != closing) R.string.app_not_open else R.string.app_only_left, called)
    }

    /** An app among the recent ones; "WhatsApp" must not find "WhatsApp Business". */
    private fun cardOf(screen: Screen, name: String) = screen.elements.firstOrNull {
        val rest = it.label.trim().lowercase().removePrefix(name.lowercase())
        rest.length < it.label.trim().length && (rest.isEmpty() || rest[0] in ",.:")
    }

    private fun dismiss(card: Element, name: String): Boolean {
        val isTaken = generateSequence(card) { it.parent }.any { it.dismiss() }
        if (!isTaken) {
            val x = (card.area.left + card.area.width / 2).coerceIn(phone.width / 10, phone.width * 9 / 10)
            phone.swipe(x, phone.height * 6 / 10, x, phone.height / 10)
        }
        pause(SWIPING)
        return until(patience) { cardOf(it, name) == null } != null
    }

    private fun closeAll() {
        phone.press(Touch.Key.RECENTS)
        pause(SETTLE)
        fun button(screen: Screen) = screen.elements.firstOrNull { it.label.trim().lowercase() in CLOSE_ALL }
        val screen = until(patience) { button(it) != null }
        if (screen == null) {
            phone.press(Touch.Key.HOME)
            cannot(R.string.nothing_to_close)
        }
        click(screen.target(button(screen)!!))
    }

    fun back() {
        uncover()
        phone.press(Touch.Key.BACK)
        settle()
    }

    /** Presses whatever belongs to [element], unless it would send or pay. */
    fun press(screen: Screen, element: Element, act: (Element) -> Unit = ::click): Question? {
        val target = screen.target(element)
        if (screen.isSend(target)) return askToSend(screen)
        val words = screen.inside(target).map { it.label } + element.label
        if (words.any(Safety::spendsMoney)) refuse(R.string.spends_money)
        act(target)
        return null
    }

    /** Like the other, but asks before anything that cannot be undone, and refuses what the user's [words] did not ask for. */
    fun press(screen: Screen, element: Element, words: String, act: (Element) -> Unit = ::click): Question? {
        val target = screen.target(element)
        val serious = screen.inside(target).map { it.label.trim() }.filter { it.isNotEmpty() }.distinct()
            .takeIf { it.size <= 2 }?.firstOrNull(Safety::isSerious)
        if (serious == null || screen.isSend(target)) return press(screen, element, act)
        if (Safety.isUnasked(serious, words)) throw CannotDo("the owner did not ask for \"$serious\"")
        return Question(context.getString(R.string.pressing, serious), isMessage = false) {
            if (!target.isStillThere()) cannot(R.string.changed)
            press(look(), target, act)
        }
    }

    fun hold(screen: Screen, element: Element, words: String) = press(screen, element, words) { if (!it.hold()) it.middle(phone::hold) }

    /** Touches a spot that shows no element, as in games and pictures. */
    fun point(x: Int, y: Int, words: String): Question? {
        val screen = look()
        val there = screen.elements.filter { it.isClickable && it.area.has(x, y) }.minByOrNull { it.area.width * it.area.height }
        if (there != null && there.area.height < phone.height / 3) return press(screen, there, words)
        // What the spot does cannot be known, so not where it might cost something.
        if (screen.elements.any { Safety.spendsMoney(it.label) }) refuse(R.string.spends_money)
        phone.tap(x, y)
        return null
    }

    private fun Area.has(x: Int, y: Int) = x in left until left + width && y in top until top + height

    /** Adds to what is there already, or replaces it if it should be [fresh]. */
    fun type(text: String, fresh: Boolean = false, into: Element? = null) {
        val screen = lookForField()
        val field = into ?: fieldOf(screen)
        val before = if (fresh) "" else typedIn(screen, field)
        val all = if (before.isEmpty() || before.endsWith(" ")) before + text else "$before $text"
        if (!field.write(all)) cannot(R.string.cannot_type)
        lastTyped = all.removePrefix(before)
    }

    /** Corrects words that were misheard. */
    private fun replace(old: String, new: String) {
        val screen = lookForField()
        val field = fieldOf(screen)
        val words = typedIn(screen, field).split(' ')
        val count = old.trim().split(' ').size
        val parts = words.windowed(count).map { it.joinToString(" ") }
        // The last one that fits, as that was typed most recently.
        val at = choose(old, parts).lastOrNull() ?: cannot(R.string.cannot_find_text, old)
        val fixed = (words.take(at) + new + words.drop(at + count)).joinToString(" ")
        if (!field.write(fixed)) cannot(R.string.cannot_type)
        lastTyped = ""
    }

    fun cannot(@StringRes reason: Int, vararg values: Any): Nothing = throw CannotDo(context.getString(reason, *values))

    private fun refuse(@StringRes reason: Int): Nothing = throw CannotDo(context.getString(reason), isFinal = true)

    /** [look], but for a page to write on, which may still be opening. */
    private fun lookForField(): Screen {
        val screen = look()
        return if (screen.field != null || until(patience) { it.field != null } == null) screen else look()
    }

    private fun fieldOf(screen: Screen): Element = screen.field ?: cannot(R.string.no_field)

    /** Searches in whatever app is open. */
    fun find(text: String) {
        uncover()
        val button = until(patience) { it.searchButton != null }?.let { look().searchButton } ?: cannot(R.string.cannot_find, "search")
        if (!button.isEditable) press(look(), button)
        type(text, fresh = true)
        // Many apps show what they find at once, and take no enter.
        val screen = look()
        if (screen.sendButton == null) fieldOf(screen).enter()
    }

    private fun typedIn(screen: Screen, field: Element) = if (chats.isEmpty(screen)) "" else field.typed

    private fun erase(all: Boolean) {
        val field = fieldOf(lookForField())
        val rest = if (all || lastTyped.isEmpty()) "" else field.typed.removeSuffix(lastTyped)
        if (!field.write(rest)) cannot(R.string.cannot_type)
        lastTyped = ""
    }

    private fun enter(): Question? {
        val screen = lookForField()
        val field = fieldOf(screen)
        // Some chat apps send with this key.
        if (screen.sendButton != null && field.typed.isNotBlank()) return askToSend(screen)
        if (!field.enter()) cannot(R.string.cannot_enter)
        return null
    }

    private fun askToSend(screen: Screen): Question {
        if (screen.sendButton == null) cannot(R.string.no_send_button)
        val text = screen.field?.typed.orEmpty()
        val app = screen.app
        val to = chats.title(screen)
        if (Chats.isChat(app) && text.isBlank()) cannot(R.string.nothing_to_send)
        return Question(context.getString(R.string.sending_to, to ?: nameOf(app))) {
            // Only what was agreed to: the same words to the same person.
            val now = until(patience) { it.app == app && it.sendButton != null }
            if (now == null || now.field?.typed.orEmpty() != text || chats.title(now) != to) cannot(R.string.changed)
            click(now.sendButton!!)
            lastTyped = ""
            val isGone = text.isBlank() || until(patience) { it.field?.typed != text } != null
            if (!isGone) cannot(R.string.maybe_not_sent)
        }
    }

    private fun sendPhoto(person: String): Question {
        val to = chats.share(album.last() ?: cannot(R.string.no_photo), person)
        return Question(context.getString(R.string.sending_to, to)) {
            // After its list of people, WhatsApp shows the photo once more before it goes.
            for (page in 1..MOST_SEND_PAGES) {
                val now = until(patience) { Chats.isShare(it) } ?: cannot(R.string.changed)
                click(now.sendButton!!)
                settle()
                if (until(patience) { !Chats.isShare(it) } != null) return@Question
            }
            cannot(R.string.maybe_not_sent)
        }
    }

    /** Leaves whatever is open, so that it cannot be taken for the page that comes next. */
    fun leave(app: String) {
        phone.press(Touch.Key.HOME)
        until(patience) { it.app != app }
    }

    private fun press(key: Touch.Key) {
        if (key == Touch.Key.LAST_APP) {
            // Pressing this twice goes to the app before.
            phone.press(Touch.Key.RECENTS)
            pause(BETWEEN_PRESSES)
            phone.press(Touch.Key.RECENTS)
        } else if (key == Touch.Key.CLOSE_ALL) {
            closeAll()
        } else if (key == Touch.Key.BRIGHTNESS_UP || key == Touch.Key.BRIGHTNESS_DOWN) {
            if (!phone.brighten(key == Touch.Key.BRIGHTNESS_UP)) refuse(R.string.cannot_brighten)
        } else {
            if (key == Touch.Key.SCREENSHOT) album.keepScreen(phone.photograph(sharp = true))
            phone.press(key)
        }
    }

    private fun tap(name: String, marks: List<Element>, act: (Element) -> Unit = ::click): Question? {
        var screen = look()
        name.toIntOrNull()?.let { marks.getOrNull(it - 1) }?.let {
            if (!it.isStillThere()) cannot(R.string.changed)
            return press(screen, it, act)
        }
        var found = labelled(screen, name)
        if (found.isEmpty()) {
            // The page may still be opening.
            until(patience) { labelled(it, name).isNotEmpty() } ?: cannot(R.string.cannot_find, name)
            screen = look()
            found = labelled(screen, name).ifEmpty { cannot(R.string.cannot_find, name) }
        }
        if (found.size > 1) {
            showMarks(found)
            cannot(R.string.which_one)
        }
        return press(screen, found.single(), act)
    }

    /** Everything called [name], once for each thing that a tap would press. */
    private fun labelled(screen: Screen, name: String): List<Element> {
        val labelled = screen.elements.filter { it.label.isNotBlank() }
        return choose(name, labelled.map { it.label }).map { labelled[it] }.distinctBy { screen.target(it).area }
    }

    private fun tappable(screen: Screen) =
        screen.elements.filter { it.isClickable || it.isEditable }.distinctBy { it.area }.ifEmpty { cannot(R.string.cannot_see) }

    private fun showMarks(elements: List<Element>) {
        marked = elements
        mark(elements.mapIndexed { i, element -> Mark(i + 1, element.area) })
    }

    private fun click(element: Element) {
        if (!element.click()) element.middle(phone::tap)
    }

    private fun Element.middle(touch: (Int, Int) -> Unit) = touch(area.left + area.width / 2, area.top + area.height / 2)

    /** Which app it is and what is written there, from top to bottom, but not its buttons, and not for minutes. */
    private fun readScreen(screen: Screen) {
        val visible = screen.elements.filter { it.area.height > 0 && it.label.isNotBlank() }.sortedBy { it.area.top }
        if (visible.isEmpty()) cannot(R.string.cannot_see)
        val words = visible.filter { it.isText && !it.isClickable }.ifEmpty { visible }.map { it.label.trim() }
        val all = (listOf(context.getString(R.string.this_is, nameOf(screen.app))) + words.distinct()).joinToString(". ")
        read(if (all.length > MOST_READ) all.take(MOST_READ).substringBeforeLast(' ') + "…" else all)
    }

    private fun scroll(touch: Touch.Scroll) {
        val screen = look()
        val forward = touch.toward == Touch.Toward.DOWN || touch.toward == Touch.Toward.LEFT
        if (touch.far == Touch.Far.END) {
            val list = screen.elements.filter { it.isScrollable }.maxByOrNull { it.area.width * it.area.height }
            var pages = 0
            while (list != null && pages++ < MOST_PAGES && list.scroll(forward)) pause(LOOK_AGAIN)
            return
        }
        swipe(touch.toward, if (touch.far == Touch.Far.LITTLE) 0.2f else 0.5f)
    }

    /** Like a finger: to see what is further down, it moves up. */
    fun swipe(toward: Touch.Toward, part: Float = 0.5f) {
        val forward = toward == Touch.Toward.DOWN || toward == Touch.Toward.LEFT
        val isUpright = toward == Touch.Toward.UP || toward == Touch.Toward.DOWN
        val length = ((if (isUpright) phone.height else phone.width) * part * if (forward) -1 else 1).toInt()
        val (x, y) = phone.width / 2 to phone.height / 2
        if (isUpright) phone.swipe(x, y - length / 2, x, y + length / 2) else phone.swipe(x - length / 2, y, x + length / 2, y)
        pause(SWIPING)
    }

    fun nameOf(app: String): String = try {
        context.packageManager.run { getApplicationLabel(getApplicationInfo(app, 0)).toString() }
    } catch (_: PackageManager.NameNotFoundException) {
        app
    }

    companion object {
        private const val SETTLE = 400L
        /** Longest waits for a page to change, and to stand still. */
        private const val UNCHANGED = 500L
        private const val SLOWEST = 1_200L
        const val LOOKING = 2_000L
        const val HURRIED = 700L
        const val OPENING = 5_000L
        private const val LOOK_AGAIN = 100L
        private const val BETWEEN_PRESSES = 500L
        private const val LOADING = 1_500L
        private const val SWIPING = 400L
        private val CLOSE_ALL = setOf("close all", "clear all")
        private const val MOST_SEND_PAGES = 2
        private const val MOST_PAGES = 40
        private const val MOST_READ = 250

        /** Which of [names] was meant; several if it is not clear. */
        fun choose(wanted: String, names: List<String>): List<Int> =
            Engine.choose(wanted, names.joinToString("\n") { it.replace('\n', ' ') }).toList()
    }
}
