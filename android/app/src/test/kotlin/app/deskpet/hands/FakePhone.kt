package app.deskpet.hands

import app.deskpet.core.Area
import app.deskpet.core.Touch

/** A pretend phone with a pretend WhatsApp. */
class FakePhone(private vararg val people: String) : Phone {
    class Item(
        override var label: String, private val y: Int, override val id: String = "", override val parent: Element? = null,
        override val isClickable: Boolean = false, override val isEditable: Boolean = false,
        override val isPassword: Boolean = false, override val isScrollable: Boolean = false,
        private val onDismiss: (() -> Unit)? = null, private val onClick: () -> Unit = {}, private val onWrite: (String) -> Unit = {}, override val typed: String = "", override val isText: Boolean = true,
    ) : Element {
        override val area = Area(0, y, 1080, 90)
        override val isFocused = isEditable
        override fun click() = isClickable.also { if (it) onClick() }
        override fun write(text: String) = isEditable.also { if (it) onWrite(text) }
        override fun enter() = false
        override fun hold() = false
        override fun edit(how: Touch.Edit) = isEditable.also { if (it) edits += how }
        val edits = mutableListOf<Touch.Edit>()
        override fun scroll(forward: Boolean) = false
        override fun dismiss() = onDismiss != null && true.also { onDismiss() }
        override fun isStillThere() = true
    }

    enum class Page { HOME, LIST, SEARCH, CHAT, PEOPLE, SHARE, BANK, PASSWORD, SHOP, RECENTS }

    var page = Page.HOME
    var person = ""
    var draft = ""
    private var query = ""
    val sent = mutableListOf<String>()
    val pressed = mutableListOf<String>()

    /** Cards of the recent apps, and whether they can be closed without a swipe. */
    val recent = mutableListOf("WhatsApp Business", "WhatsApp", "YouTube")
    var isHelpful = true
    var isStubborn = false
    private var before = Page.HOME

    override val width = 1080
    override val height = 2400

    /** The pet's own page is in front, so nothing else can be seen or pressed. */
    override var isCovered = false

    override fun app() = screen()?.app
    override fun screen(): Screen? = if (isCovered) null else open()

    private fun open(): Screen = when (page) {
        Page.HOME -> Screen("com.sec.android.app.launcher", listOf(button("Phone", 100) {}))
        Page.LIST -> Screen("com.whatsapp", listOf(button("Search", 100) { page = Page.SEARCH }) + rows(people.toList()))
        Page.SEARCH -> Screen(
            "com.whatsapp",
            listOf(Item("Search", 100, "search_input", isEditable = true, onWrite = { query = it }, typed = query)) +
                rows(people.filter { query.isNotEmpty() && it.contains(query, ignoreCase = true) }),
        )
        Page.CHAT -> chat()
        // Where WhatsApp asks whom to send a photo to, and where it shows it before it goes.
        Page.PEOPLE -> Screen("com.whatsapp", listOf(Item("Search", 100, "search_input", isEditable = true, onWrite = { query = it }, typed = query)) +
            people.filter { query.isNotEmpty() && it.contains(query, ignoreCase = true) }.mapIndexed { i, name -> button(name, 300 + i * 200) { person = name; page = Page.SHARE } })
        Page.SHARE -> Screen("com.whatsapp", listOf(
            Item("Add a caption", 2200, "caption", isEditable = true, typed = "Add a caption"),
            Item("Send", 2201, "send", isClickable = true, onClick = { sent += "$person: photo"; page = Page.CHAT }),
        ))
        Page.RECENTS -> recents()
        Page.BANK -> Screen("com.phonepe.app", listOf(button("Search", 100) { pressed += "bank" }))
        Page.PASSWORD -> Screen(
            "com.example.mail", listOf(Item("Password", 100, isEditable = true, isPassword = true), button("Next", 300) { pressed += "next" }),
        )
        Page.SHOP -> Screen("com.example.shop", listOf(button("Pay ₹500", 100) { pressed += "pay" }, button("Cart", 300) { pressed += "cart" }))
    }

    private fun recents() = Screen(
        "com.sec.android.app.launcher",
        recent.mapIndexed { i, name -> Item(name, 300 + i, onDismiss = if (isHelpful) ({ recent -= name }) else null) } +
            if (recent.isEmpty()) emptyList() else listOf(button("Close all", 2200) { recent.clear(); page = Page.HOME }),
    )

    private fun button(label: String, y: Int, onClick: () -> Unit) = Item(label, y, isClickable = true, onClick = onClick)

    private fun rows(names: List<String>) = names.flatMapIndexed { i, name ->
        val row = Item("", 300 + i * 200, isClickable = true, onClick = { person = name; draft = ""; page = Page.CHAT })
        listOf(row, Item(name, 300 + i * 200, "conversations_row_contact_name", row), Item("see you soon", 390 + i * 200, parent = row))
    }

    private fun chat(): Screen {
        val list = Item("", 200, isScrollable = true)
        fun message(text: String, y: Int, own: Boolean) = Item("", y, parent = list).let { row ->
            listOf(row, Item(text, y, "message_text", row)) + if (own) listOf(Item("Read", y, "status", row)) else emptyList()
        }
        // Like the real one, an empty field claims that its hint was typed.
        val field = Item("Message", 2200, "entry", isEditable = true, onWrite = { draft = it }, typed = draft.ifEmpty { "Message" })
        val end = if (draft.isEmpty()) button("Voice message", 2201) {} else {
            Item("Send", 2201, "send", isClickable = true, onClick = { sent += "$person: $draft"; draft = "" })
        }
        return Screen(
            "com.whatsapp",
            listOf(Item(person, 50, "conversation_contact_name"), list) + message("ok!", 500, own = true) +
                message("Are you coming?", 700, own = false) + listOf(field, end),
        )
    }

    override fun photograph(sharp: Boolean) = byteArrayOf(1)

    override fun press(key: Touch.Key) {
        pressed += key.name
        when {
            key == Touch.Key.RECENTS -> { before = page; page = Page.RECENTS }
            key == Touch.Key.BACK && page == Page.RECENTS -> page = before
            key == Touch.Key.HOME -> page = Page.HOME
            key == Touch.Key.BACK && (page == Page.CHAT || page == Page.SEARCH) -> page = Page.LIST
        }
    }

    override fun tap(x: Int, y: Int) { pressed += "tap $x $y" }
    override fun hold(x: Int, y: Int) { pressed += "hold $x $y" }
    override fun doubleTap(x: Int, y: Int) { pressed += "double tap $x $y" }
    override fun zoom(closer: Boolean) { pressed += if (closer) "zoom in" else "zoom out" }
    override fun brighten(isUp: Boolean) = mayBrighten.also { if (it) pressed += "brighter $isUp" }
    var mayBrighten = false
    override fun swipe(fromX: Int, fromY: Int, toX: Int, toY: Int) {
        pressed += "swipe ${toY - fromY}"
        if (page == Page.RECENTS && !isStubborn) recent -= "WhatsApp"
    }
}
