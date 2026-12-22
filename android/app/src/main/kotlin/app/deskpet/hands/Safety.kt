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
}
