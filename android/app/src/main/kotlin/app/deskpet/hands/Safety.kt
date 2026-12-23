package app.deskpet.hands

/** Where the pet keeps its hands off. */
object Safety {
    /** Parts of the package names of payment apps, banks and Android's own permission questions. */
    private val APPS = listOf(
        "bank", "paisa", "paytm", "phonepe", "upi", "bhim", "npci", "wallet", "spay", "samsungpay", "mobikwik", "freecharge",
        "dreamplug", "paypal", "razorpay", "lotusintouch", "sbi", "hdfc", "icici", "axis", "kotak", "zerodha", "groww",
        "upstox", "binance", "coinbase", "authenticator", "permissioncontroller", "packageinstaller",
    )
    private val NAMES = Regex("""\b(bank|banking|pay|payments?|upi|wallet)\b""", RegexOption.IGNORE_CASE)
    private val BUTTONS = Regex("""\b(pay|upi|buy now|place order)\b""", RegexOption.IGNORE_CASE)
    private val SECRETS = Regex("""\b(upi pin|enter pin|cvv|otp|one[- ]time password)\b""", RegexOption.IGNORE_CASE)

    /** [name] is what the user calls the app with this [packageName]. */
    fun isPrivateApp(packageName: String, name: String) =
        APPS.any { it in packageName.lowercase() } || NAMES.containsMatchIn(name)

    /** Passwords and PINs, which are none of the pet's business. */
    fun asksForSecret(screen: Screen) = screen.elements.any {
        it.isPassword || (it.isEditable && SECRETS.containsMatchIn(it.label))
    } || screen.elements.any { it.label.length < 40 && it.label.contains("UPI PIN", ignoreCase = true) }

    fun spendsMoney(button: String) = button.length < 40 && BUTTONS.containsMatchIn(button)

    /** What cannot be undone or reaches other people: a button's word, and how the user may have asked for it. */
    private val SERIOUS = listOf(
        "delete|remove|erase|clear|uninstall|reset|format" to "delete|remove|erase|clear|uninstall|reset|format|clean|hata|mita|nikal|हटा|मिटा|निकाल|डिलीट",
        "call|voice call|video call|audio call|dial" to "call|phone|ring|dial|कॉल|फोन|फ़ोन",
        "post|publish|tweet|reply|comment|submit|upload|forward" to
            "post|publish|tweet|reply|comment|submit|upload|forward|share|send|answer|tell|write|say|jawab|bhej|likh|bol|जवाब|भेज|लिख|बोल|पोस्ट",
        "block|report" to "block|report|ब्लॉक",
        "leave|exit group|log ?out|sign ?out|deactivate" to "leave|exit|log ?out|sign ?out|deactivate|chhod|chod|छोड़",
        "accept|confirm|join|subscribe|install" to "accept|confirm|join|subscribe|install|haan|इंस्टॉल",
    ).map { (button, asked) -> Regex("^($button)\\b", RegexOption.IGNORE_CASE) to Regex(asked, RegexOption.IGNORE_CASE) }

    fun isSerious(button: String) = button.length < 30 && SERIOUS.any { (it, _) -> it.containsMatchIn(button) }

    /** Whether [button], or a command, does something serious that the user's own [words] did not mention. */
    fun isUnasked(button: String, words: String) =
        SERIOUS.any { (it, asked) -> it.containsMatchIn(button.trim()) && !asked.containsMatchIn(words) }

    private val CARD = Regex("""\b(?:\d[ -]?){13,19}\b""")
    private val CODE_WORDS = Regex("""\b(otp|code|password|passcode|pin|cvv)\b|ओटीपी|कोड""", RegexOption.IGNORE_CASE)
    private val CODE = Regex("""\b\d{3}[ -]?\d{1,5}\b""")

    /** [text] without card numbers and one-time codes, for others to read. */
    fun hide(text: String): String {
        val noCards = text.replace(CARD, "[hidden]")
        return if (CODE_WORDS.containsMatchIn(noCards)) noCards.replace(CODE, "[hidden]") else noCards
    }
}
