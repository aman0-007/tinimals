package app.deskpet.hands

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.net.Uri
import android.provider.ContactsContract.Data
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import app.deskpet.R
import java.util.Locale

/** Finds its way around WhatsApp. */
class Chats(private val context: Context, private val hands: Hands) {
    /** [address] is how WhatsApp itself calls them. */
    private class Person(val name: String, val chat: Uri, val address: String?)

    /** Whom the open chat is with, or null outside a chat. */
    fun title(screen: Screen): String? {
        if (!isChat(screen.app)) return null
        screen.named(NAME)?.let { return it.label }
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
        numberOf(wanted)?.let { return openChat(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$it")), wanted) }
        val person = contact(wanted)
        // Groups are not among the contacts.
        if (person == null) search(wanted) else openChat(Intent(Intent.ACTION_VIEW).setDataAndType(person.chat, PROFILE), person.name)
    }

    /**
     * Has WhatsApp get ready to send [photo] to [wanted], a name or a number, and
     * returns whom it goes to. It is not sent before somebody presses the button.
     */
    fun share(photo: Uri, wanted: String): String {
        val now = hands.until(0) { isChat(it.app) }
        val isOpen = wanted.trim().lowercase() in PRONOUNS
        val name = if (isOpen) now?.let(::title) ?: hands.cannot(R.string.not_in_chat) else wanted
        val number = numberOf(name)
        val person = if (number == null) contact(name) else null
        val address = number?.let { "$it@s.whatsapp.net" } ?: person?.address
        if (now != null) hands.leave(now.app)
        val share = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, photo).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // With this, WhatsApp need not ask for whom it is.
        start((if (address == null) share else share.putExtra("jid", address)).setPackage(WHATSAPP).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        hands.settle(WHATSAPP)
        val page = hands.until(Hands.OPENING) { isShare(it) || isChat(it.app) && it.searchButton != null } ?: hands.cannot(R.string.photo_not_shared)
        val to = person?.name ?: name
        if (!isShare(page)) {
            seek(page, to)
            hands.until(Hands.OPENING, ::isShare) ?: hands.cannot(R.string.photo_not_shared)
        }
        return to
    }

    /** Whom of the contacts is called [wanted], or null if nobody is. */
    private fun contact(wanted: String): Person? {
        val people = people()
        val found = Hands.choose(wanted, people.map { it.name }).map { people[it] }.distinctBy { it.name }
        if (found.size > 1) which(found.map { it.name })
        return found.singleOrNull()
    }

    /** [wanted] as a phone number with its country, but without a plus, or null if it is a name. */
    private fun numberOf(wanted: String): String? {
        val digits = wanted.filter { it.isDigit() }
        if (digits.length < SHORTEST_NUMBER || wanted.any { it.isLetter() }) return null
        val sim = context.getSystemService(TelephonyManager::class.java)
        val country = sim?.simCountryIso.orEmpty().ifEmpty { sim?.networkCountryIso.orEmpty() }.ifEmpty { Locale.getDefault().country }
        return PhoneNumberUtils.formatNumberToE164(wanted, country.uppercase())?.removePrefix("+") ?: digits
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

    /** Opens [chat], the way to somebody called [name]. */
    private fun openChat(chat: Intent, name: String) {
        val before = hands.until(0) { isChat(it.app) }?.let(::title)
        start(chat.setPackage(WHATSAPP).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        // WhatsApp may write the name in another way than the contacts do.
        hands.until(Hands.OPENING) { page -> isWith(page, name) || title(page).let { it != null && it != before } }
            ?: hands.cannot(R.string.chat_not_open, name)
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
        seek(screen, wanted)
        hands.until(Hands.OPENING) { isWith(it, wanted) } ?: hands.cannot(R.string.chat_not_open, wanted)
    }

    /** Searches for [wanted] on a page with a list of chats, and taps the one that fits. */
    private fun seek(screen: Screen, wanted: String) {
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
        val columns = arrayOf(Data._ID, Data.DISPLAY_NAME, Data.DATA1)
        val people = mutableListOf<Person>()
        context.contentResolver.query(Data.CONTENT_URI, columns, "${Data.MIMETYPE} = ?", arrayOf(PROFILE), null)?.use {
            while (it.moveToNext()) {
                val name = it.getString(1) ?: continue
                people += Person(name, ContentUris.withAppendedId(Data.CONTENT_URI, it.getLong(0)), it.getString(2)?.takeIf { address -> '@' in address })
            }
        }
        return people
    }

    companion object {
        fun isChat(app: String) = app in APPS

        /** Whether a photo waits there for its button to be pressed, rather than the words in a chat. */
        fun isShare(screen: Screen) = isChat(screen.app) && screen.sendButton != null && screen.named(NAME) == null

        private const val NAME = "conversation_contact_name"
        private const val SHORTEST_NUMBER = 7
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
