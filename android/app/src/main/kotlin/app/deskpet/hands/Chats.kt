package app.deskpet.hands

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.net.Uri
import android.provider.ContactsContract.Data
import app.deskpet.R

/** Finds its way around WhatsApp. */
class Chats(private val context: Context, private val hands: Hands) {
    private class Person(val name: String, val chat: Uri)

    /** Whom the open chat is with, or null outside a chat. */
    fun title(screen: Screen): String? {
        if (!isChat(screen.app)) return null
        screen.named("conversation_contact_name")?.let { return it.label }
        // Should that name ever change: the first words above a field to write in.
        val field = screen.field?.takeUnless { it.id.contains("search") } ?: return null
        return screen.elements.firstOrNull { !it.isClickable && !it.isEditable && it.label.isNotBlank() }
            ?.takeIf { field.area.top > it.area.bottom + it.area.height * 4 }?.label
    }

    /**
     * Whether nothing was written yet. WhatsApp reports the hint in its empty field as if it
     * was typed, but shows the button to send only once there is something to send.
     */
    fun isEmpty(screen: Screen) = title(screen) != null && screen.sendButton == null

    /** Opens the chat with [wanted], from the contacts if allowed, or else by searching in WhatsApp. */
    fun open(wanted: String) {
        val now = hands.until(0) { isChat(it.app) }
        if (now != null && title(now) != null && wanted.trim().lowercase() in PRONOUNS) return
        if (now != null && isWith(now, wanted)) return
        // Often it is in the list that is open already.
        if (now != null && title(now) == null) matches(now, wanted).singleOrNull()?.let {
            hands.press(hands.look(), it)
            if (hands.until(hands.patience) { page -> isWith(page, wanted) } != null) return
        }
        val people = people()
        val found = Hands.choose(wanted, people.map { it.name }).map { people[it] }.distinctBy { it.name }
        when {
            found.size > 1 -> which(found.map { it.name })
            found.size == 1 -> openContact(found.single())
            // Groups are not among the contacts.
            else -> search(wanted)
        }
    }

    /** What the lowest message in the open chat says. */
    fun lastMessage(screen: Screen): String {
        if (!isChat(screen.app)) hands.cannot(R.string.not_in_chat)
        val message = screen.elements.lastOrNull { it.id == "message_text" && it.label.isNotBlank() }
            ?: hands.cannot(if (screen.field == null) R.string.not_in_chat else R.string.no_message)
        // Only the user's own messages have ticks.
        val row = generateSequence(message) { it.parent }.takeWhile { it.parent?.isScrollable != true }.last()
        val isOwn = generateSequence(message) { it.parent }.any { it.isScrollable } && screen.inside(row).any { it.id == "status" }
        val text = message.label.take(LONGEST)
        return if (isOwn) context.getString(R.string.you_wrote, text) else text
    }

    private fun isWith(screen: Screen, person: String) = title(screen)?.let { Hands.choose(person, listOf(it)).isNotEmpty() } == true

    private fun which(names: List<String>): Nothing =
        hands.cannot(R.string.which_person, names.take(4).joinToString(", "))

    private fun openContact(person: Person) {
        val chat = Intent(Intent.ACTION_VIEW).setDataAndType(person.chat, PROFILE).setPackage(WHATSAPP)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val before = hands.until(0) { isChat(it.app) }?.let(::title)
        start(chat)
        // WhatsApp may write the name in another way than the contacts do.
        hands.until(Hands.OPENING) { page -> isWith(page, person.name) || title(page).let { it != null && it != before } }
            ?: hands.cannot(R.string.chat_not_open, person.name)
    }

    private fun search(wanted: String) {
        if (hands.until(0) { isChat(it.app) } == null) {
            start(context.packageManager.getLaunchIntentForPackage(WHATSAPP) ?: hands.cannot(R.string.no_whatsapp))
        }
        var screen = hands.until(Hands.OPENING) { isChat(it.app) && it.elements.isNotEmpty() }
            ?: hands.cannot(R.string.chat_not_open, wanted)
        // Out of other chats and pages, until there is a search.
        var steps = 0
        while (title(screen) != null || screen.searchButton == null) {
            if (steps++ == MOST_BACK) hands.cannot(R.string.chat_not_open, wanted)
            hands.back()
            screen = hands.until(hands.patience) { it.elements.isNotEmpty() && isChat(it.app) }
                ?: hands.cannot(R.string.chat_not_open, wanted)
        }
        val button = screen.searchButton!!
        hands.press(screen, button)
        hands.until(hands.patience) { it.field != null } ?: hands.cannot(R.string.chat_not_open, wanted)
        hands.type(wanted, fresh = true)
        var results = hands.until(hands.patience) { matches(it, wanted).isNotEmpty() }
        if (results == null && wanted.length > BEGINNING) {
            // It may be spelled in another way, which the first letters seldom are.
            hands.type(wanted.take(BEGINNING), fresh = true)
            results = hands.until(hands.patience) { matches(it, wanted).isNotEmpty() }
        }
        if (results == null) hands.cannot(R.string.no_chat, wanted)
        val found = matches(results, wanted)
        if (found.size > 1) which(found.map { it.label })
        hands.press(results, found.single())
        hands.until(Hands.OPENING) { isWith(it, wanted) } ?: hands.cannot(R.string.chat_not_open, wanted)
    }

    private fun matches(screen: Screen, wanted: String): List<Element> {
        val rows = screen.elements.filter { !it.isEditable && it.label.isNotBlank() }
        val names = rows.filter { it.id == "conversations_row_contact_name" }.ifEmpty { rows }
        return Hands.choose(wanted, names.map { it.label }).map { names[it] }.distinctBy { it.label }
    }

    private fun start(intent: Intent) = try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        hands.cannot(R.string.no_whatsapp)
    }

    /** WhatsApp adds its chats to the phone's contacts. */
    private fun people(): List<Person> {
        if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PERMISSION_GRANTED) return emptyList()
        val columns = arrayOf(Data._ID, Data.DISPLAY_NAME)
        val people = mutableListOf<Person>()
        context.contentResolver.query(Data.CONTENT_URI, columns, "${Data.MIMETYPE} = ?", arrayOf(PROFILE), null)?.use {
            while (it.moveToNext()) {
                val name = it.getString(1) ?: continue
                people += Person(name, ContentUris.withAppendedId(Data.CONTENT_URI, it.getLong(0)))
            }
        }
        return people
    }

    companion object {
        fun isChat(app: String) = app in APPS

        private const val WHATSAPP = "com.whatsapp"
        private val APPS = setOf(WHATSAPP, "com.whatsapp.w4b")
        /** Whoever the open chat is with. */
        private val PRONOUNS = setOf("him", "her", "them", "this", "this person", "that person", "this one", "usko", "isko", "unko", "inko", "this guy", "this group", "the group")
        const val PROFILE = "vnd.android.cursor.item/vnd.com.whatsapp.profile"
        const val MOST_BACK = 4
        const val BEGINNING = 2
        const val LONGEST = 300
    }
}
