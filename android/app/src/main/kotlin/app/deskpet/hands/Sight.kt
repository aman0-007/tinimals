package app.deskpet.hands

/** A [screen] in words, for a mind that cannot see it. What can be touched has a number, which is its place in [things] plus one. */
class Sight(screen: Screen, private val width: Int, private val height: Int) {
    val things: List<Element>
    val text: String

    init {
        val things = mutableListOf<Element>()
        val lines = mutableListOf<String>()
        // Words are told once, with the thing that a tap on them would press.
        for (element in screen.elements) {
            if (lines.size >= MOST_LINES) break
            if (element.area.height <= 0 || element.area.width <= 0) continue
            val canTouch = element.isClickable || element.isEditable || element.isScrollable
            val words = when {
                element.isEditable -> if (element.typed.isEmpty()) "empty, for: ${element.label}" else element.typed
                element.isClickable -> wordsOf(screen, element)
                else -> element.label
            }
            if (!canTouch && (words.isBlank() || !stands(screen, element))) continue
            val kind = when {
                !canTouch -> ""
                element.isEditable -> "field "
                element.isClickable -> "button "
                else -> "list "
            }
            val name = words.ifBlank { element.id.replace('_', ' ') }
            val number = if (canTouch) "[${things.also { it += element }.size}] $kind" else ""
            val shown = Safety.hide(name.replace(Regex("\\s+"), " ").trim())
            lines += "$number\"${if (shown.length > LONGEST) shown.take(LONGEST) + "…" else shown}\"${where(element)}"
        }
        this.things = things
        text = lines.joinToString("\n")
    }

    /** Whether no other line tells its words. */
    private fun stands(screen: Screen, element: Element) = screen.target(element).let { it === element || !it.isClickable }

    private fun wordsOf(screen: Screen, button: Element) = screen.inside(button)
        .filter { it.label.isNotBlank() && (it === button || screen.target(it) === button) }
        .map { it.label.trim() }.distinct().joinToString(" | ")

    private fun where(element: Element) = element.area.run {
        " x ${left * 100 / width}-${(left + this.width) * 100 / width} y ${(top + this.height / 2) * 100 / this@Sight.height}"
    }

    private companion object {
        const val MOST_LINES = 150
        const val LONGEST = 300
    }
}
