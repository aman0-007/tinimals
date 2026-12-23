package app.deskpet.mind

/** Tells sentences that need a look at the screen from others, without asking anyone. */
object AboutScreen {
    /** What people name when they talk about what they see, in English and Hinglish. */
    private val THINGS = Regex(
        """\b(this|here|screen|page|chats?|messages?|msgs?|reply|replied|comments?|video|reel|post|story|photo|picture|button|list|link|article|mail|email|""" +
            """write to me|wrote|text me|texted|yeh?|ye|isko|isme|yahan?|likha|jawab)\b|यह|ये|इस|यहाँ|मैसेज|चैट|जवाब|लिखा""",
        RegexOption.IGNORE_CASE,
    )

    /** These have commands of their own, or ask about the world. */
    private val OTHERS = Regex("""\b(weather|remind|reminder|timer|alarm|call|navigate|take a|flashlight|who is|who was|this (morning|evening|week|month|year))\b""", RegexOption.IGNORE_CASE)

    fun isLikely(sentence: String) = THINGS.containsMatchIn(sentence) && !OTHERS.containsMatchIn(sentence)
}
