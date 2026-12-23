package app.deskpet.mind

/** Tells whether a sentence sounds like it is for the pet, when it has not been talked to for a while. */
object Attention {
    private val STARTS = Regex(
        """^(hey |ok |okay |please |now |and |then |can|could|will|would|what|who|when|where|why|how|which|is|are|do|does|did|open|close|go|scroll|swipe|tap|click|press|type|write|send|""" +
            """read|tell|show|find|search|play|pause|stop|start|set|turn|switch|take|make|call|message|remind|reply|answer|summari[sz]e|translate|explain|choose|pick|check|give|look|order|book|every|whenever|if|remember|forget|brief)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val HINDI = Regex(
        """\b(kya|kaise|kaun|kab|kahan|kitn[aei]|batao|bata|karo|kardo|kholo|dikhao|sunao|bolo|padho|bhejo|likho|lagao|chalao|jao)\b|क्या|कैसे|कौन|कब|कहाँ|कितन|बताओ|करो|खोलो|दिखाओ|सुनाओ|पढ़ो|भेजो|लिखो|लगाओ|चलाओ""",
        RegexOption.IGNORE_CASE,
    )

    /** [names] are what the pet answers to, separated by commas. */
    fun isFor(sentence: String, names: String): Boolean {
        val words = sentence.trim()
        val called = names.split(',').map { it.trim().removePrefix("hey ").trim() }.filter { it.length > 2 }
        return called.any { words.contains(it, ignoreCase = true) } || STARTS.containsMatchIn(words) || HINDI.containsMatchIn(words)
    }
}
