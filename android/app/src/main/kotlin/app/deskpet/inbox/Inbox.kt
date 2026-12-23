package app.deskpet.inbox

/** What another app reported in a notification. */
data class Notice(
    /** Android's name for it; an update keeps the same one. */
    val key: String,
    /** The app's package name, and what the user calls it. */
    val app: String,
    val appName: String,
    val from: String,
    /** The newest last. */
    val texts: List<String>,
    val isMessage: Boolean,
    /** In milliseconds since the phone started. */
    val at: Long,
    /** Answers it without opening the app. Returns false if that is no longer possible. Null if it never was. */
    val reply: ((String) -> Boolean)? = null,
)

/** Somebody is calling. Both return false if it could not be done. */
class Caller(val name: String, val pickUp: () -> Boolean, val hangUp: () -> Boolean)

/** The notifications that are there, and which of them the user has heard. Main thread only. */
class Inbox {
    private val notices = LinkedHashMap<String, Notice>()
    private val heard = HashSet<String>()

    /** The message read out last, which "reply" means. */
    private var read: Notice? = null

    /** Returns false if it says nothing new. */
    fun add(notice: Notice): Boolean {
        val before = notices[notice.key]
        val texts = notice.texts.filter { it.isNotBlank() }
        val fresh = if (before == null) texts else texts.filterNot { it in before.texts }
        if (fresh.isEmpty()) return false
        // What was heard already is not told again.
        val kept = if (before == null || notice.key in heard) emptyList() else before.texts
        notices.remove(notice.key)
        notices[notice.key] = notice.copy(texts = (kept + fresh).takeLast(MOST_TEXTS))
        heard -= notice.key
        while (notices.size > MOST) remove(notices.keys.first())
        return true
    }

    fun remove(key: String) {
        notices.remove(key)
        heard -= key
    }

    fun clear() {
        notices.clear()
        heard.clear()
        read = null
    }

    fun find(keys: Collection<String>) = unheard().filter { it.key in keys }

    /** Not read out yet, messages first. */
    fun unheard() = notices.values.filterNot { it.key in heard }.sortedByDescending { it.isMessage }

    fun markHeard(all: List<Notice>) {
        heard += all.map { it.key }
        all.lastOrNull { it.reply != null }?.let { read = it }
    }

    /** What the user would answer now: the message heard last, or else the newest one. */
    fun toAnswer(now: Long): Notice? =
        (read?.takeIf { now - it.at < ANSWER_MILLIS } ?: notices.values.lastOrNull { it.reply != null })?.takeIf { now - it.at < ANSWER_MILLIS }

    private companion object {
        const val MOST = 40
        const val MOST_TEXTS = 6
        const val ANSWER_MILLIS = 30 * 60_000L
    }
}
