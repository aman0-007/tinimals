package app.deskpet.ui

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.annotation.StringRes
import app.deskpet.R
import kotlin.math.roundToInt

// The few building blocks that every screen of the app is made of.

fun Context.dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
fun View.dp(value: Int) = context.dp(value)

fun Context.column(content: LinearLayout.() -> Unit) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    content()
}

fun Context.card(@StringRes title: Int, content: LinearLayout.() -> Unit) = column {
    background = CardDrawable(context)
    setPadding(dp(16), dp(12), dp(16), dp(14))
    layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(14) }
    addView(text(getString(title), 17f, bold = true).apply { setPadding(0, 0, 0, dp(6)) })
    content()
}

fun Context.text(words: String, size: Float = 15f, @ColorRes color: Int = R.color.ink, bold: Boolean = false) =
    TextView(this).apply {
        text = words
        textSize = size
        setTextColor(getColor(color))
        typeface = Typeface.create(Typeface.MONOSPACE, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

fun Context.bigText(words: String) = text(words, 26f, bold = true).apply { setPadding(0, dp(20), 0, dp(20)) }

fun Context.button(@StringRes label: Int, onClick: () -> Unit) = text(getString(label), 15f, bold = true).apply {
    gravity = Gravity.CENTER
    minHeight = dp(52)
    setPadding(dp(14), dp(8), dp(14), dp(8))
    val face = CardDrawable(context, fill = getColor(R.color.accent))
    // The inset is the gap between neighbouring buttons.
    background = pressable(InsetDrawable(face, 0, dp(4), 0, dp(4)))
    actAsButton(onClick)
}

fun Context.menuRow(label: String, onClick: () -> Unit) = text(label).apply {
    gravity = Gravity.CENTER_VERTICAL
    minHeight = dp(44)
    setPadding(dp(12), 0, dp(16), 0)
    background = pressable(null)
    actAsButton(onClick)
}

/** A line of text with something to tap at its end. */
fun Context.row(label: String, end: View) = LinearLayout(this).apply {
    gravity = Gravity.CENTER_VERTICAL
    minimumHeight = dp(48)
    addView(text(label), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
    addView(end)
}

fun Context.link(words: String, onClick: () -> Unit) = text(words, 15f, R.color.link, bold = true).apply {
    gravity = Gravity.CENTER
    minHeight = dp(48)
    minWidth = dp(48)
    setPadding(dp(8), 0, dp(8), 0)
    background = pressable(null)
    actAsButton(onClick)
}

/** A line to type in; [onDone] runs for the keyboard's tick. */
fun Context.field(words: String, description: String, onDone: () -> Unit) = EditText(this).apply {
    setText(words)
    contentDescription = description
    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    imeOptions = EditorInfo.IME_ACTION_DONE
    typeface = Typeface.MONOSPACE
    textSize = 15f
    setTextColor(getColor(R.color.ink))
    setOnEditorActionListener { _, _, _ -> onDone(); false }
}

/** [field] with a button to save it. */
fun Context.fieldRow(field: EditText, onSave: () -> Unit) = LinearLayout(this).apply {
    gravity = Gravity.CENTER_VERTICAL
    addView(field, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
    addView(link(getString(R.string.save), onSave))
}

@Suppress("UseSwitchCompatOrMaterialCode") // Not worth a library.
fun Context.toggle(@StringRes label: Int, on: Boolean, onChange: (Boolean) -> Unit) = Switch(this).apply {
    text = getString(label)
    textSize = 15f
    typeface = Typeface.MONOSPACE
    setTextColor(getColor(R.color.ink))
    minHeight = dp(48)
    isChecked = on
    val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
    thumbTintList = ColorStateList(states, intArrayOf(getColor(R.color.accent), getColor(R.color.faded)))
    trackTintList = ColorStateList(states, intArrayOf(getColor(R.color.accent), getColor(R.color.faded)))
    setOnCheckedChangeListener { _, checked -> onChange(checked) }
}

/** Shows [content] as a scrolling page that stays clear of the system bars. */
fun Activity.showPage(content: ViewGroup) {
    val scroll = ScrollView(this).apply {
        isFillViewport = true
        clipToPadding = false
        setBackgroundColor(getColor(R.color.page))
        addView(content, ViewGroup.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }
    // The same on every Android version: the page draws behind the bars.
    window.setDecorFitsSystemWindows(false)
    val gap = dp(16)
    scroll.setOnApplyWindowInsetsListener { view, insets ->
        val bars = insets.getInsets(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime(),
        )
        view.setPadding(gap + bars.left, gap + bars.top, gap + bars.right, gap + bars.bottom)
        WindowInsets.CONSUMED
    }
    setContentView(scroll)
}

private fun View.actAsButton(onClick: () -> Unit) {
    accessibilityDelegate = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.className = "android.widget.Button"
        }
    }
    setOnClickListener { onClick() }
}

private fun Context.pressable(face: android.graphics.drawable.Drawable?) = RippleDrawable(
    ColorStateList.valueOf(getColor(R.color.ripple)), face, if (face == null) android.graphics.drawable.ColorDrawable(-1) else null,
)
