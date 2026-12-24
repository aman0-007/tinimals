package app.deskpet.voice

/**
 * Splits names such as "hey fox" into the word pieces the wake-word model
 * knows. [table] has one piece and its log likelihood per line.
 */
class WakeWords(table: String) {
    private val scores: Map<String, Float> = table.lineSequence().filter { it.isNotBlank() }.associate {
        val (piece, score) = it.split(' ')
        piece to score.toFloat()
    }

    /** The model's spelling of all [names], or null if one of them cannot be used. */
    fun encode(names: String): String? {
        val each = split(names).flatMap { name -> listOf(encodeName(name) ?: return null) + alikes(name).mapNotNull(::encodeName) }
        return each.distinct().joinToString("/").ifEmpty { null }
    }

    /** What the model often hears instead, measured with many voices. */
    private fun alikes(name: String): List<String> = ALIKES.flatMap { (word, others) ->
        val whole = Regex("\\b$word\\b", RegexOption.IGNORE_CASE)
        if (whole.containsMatchIn(name)) others.map { whole.replace(name, it) } else emptyList()
    }

    private fun encodeName(name: String): String? {
        val words = name.uppercase().split(' ').map(::simplify)
        // Anything shorter is heard in every other sentence.
        if (words.sumOf { it.length } < MIN_LETTERS) return null
        return words.map { pieces(it) ?: return null }.flatten().joinToString(" ")
    }

    /** The likeliest way to build [word], found for ever longer beginnings of it. */
    private fun pieces(word: String): List<String>? {
        val text = "$WORD_START$word"
        val best = arrayOfNulls<Pair<Float, List<String>>>(text.length + 1)
        best[0] = 0f to emptyList()
        for (end in 1..text.length) {
            for (start in 0 until end) {
                val (before, pieces) = best[start] ?: continue
                val piece = text.substring(start, end)
                val score = before + (scores[piece] ?: continue)
                if (score > (best[end]?.first ?: Float.NEGATIVE_INFINITY)) best[end] = score to pieces + piece
            }
        }
        return best[text.length]?.second
    }

    companion object {
        private const val WORD_START = '▁'
        private const val MIN_LETTERS = 5
        private val ALIKES = mapOf(
            "panda" to listOf("pander", "pande"),
            "lion" to listOf("line"),
            "stormy" to listOf("stormi", "story"),
            "ember" to listOf("amber"),
            "hey ember" to listOf("he ember"),
            "rusty" to listOf("rust"),
            "hey rusty" to listOf("he rusty"),
            "hooty" to listOf("hootie"),
            "turtle" to listOf("tertle"),
            "hey pockets" to listOf("he pockets"),
            "hey benny" to listOf("he benny"),
            "rabbit" to listOf("rabit", "rabbits"),
            "bunny" to listOf("bunnie"),
            "clover" to listOf("clova"),
        )

        fun split(names: String): List<String> =
            names.split(',', '\n').map { it.trim().replace(Regex("\\s+"), " ") }.filter { it.isNotEmpty() }

        /** "FOXYY" is said like "FOXY", and "HEYYY" like "HEY". */
        private fun simplify(word: String) = word.replace(Regex("Y{2,}"), "Y").replace(Regex("(.)\\1{2,}"), "$1")
    }
}
