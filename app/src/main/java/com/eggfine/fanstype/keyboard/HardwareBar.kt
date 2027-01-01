package com.eggfine.fanstype.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Insets
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Look
import com.eggfine.fanstype.settings.Preferences
import kotlin.math.roundToInt

/** All there is on screen while a keyboard is connected to the phone: the candidates, the language, and a button for the keys. */
@SuppressLint("ViewConstructor") // Created in code by the service only
class HardwareBar(
    context: Context,
    private val look: Look,
    preferences: Preferences,
    onSelect: (Int) -> Unit,
    /** The user holds a candidate, which the [AskBar] can ask about. Returns whether it does. */
    onHold: AskBar.(Int, String) -> Boolean,
    onMore: (Int, Int) -> List<String>,
    onSwitchLanguage: () -> Unit,
    onKeys: () -> Unit,
    feedback: Feedback,
) : FrameLayout(context) {
    private val row = LinearLayout(context)
    private val askBar: AskBar = AskBar(context, look, feedback) { isCovered ->
        row.importantForAccessibility = if (isCovered) IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else IMPORTANT_FOR_ACCESSIBILITY_AUTO
        if (!isCovered) closedAt = SystemClock.uptimeMillis()
    }
    private var closedAt = 0L
    val bar = CandidateBar(context, look, onSelect, onHold = { index, word -> askBar.onHold(index, word) }, onMore, feedback).apply { numbered = true }
    private val language = text(look.labelSize, look.text)
    private val languageButton = FrameLayout(context)
    private val hint = text(look.labelSize * HINT_SIZE, look.hint)
    private val keys = panelButton(context, look, R.drawable.ic_keyboard, R.string.show_keys, feedback) {
        if (SystemClock.uptimeMillis() - closedAt > ViewConfiguration.getDoubleTapTimeout()) onKeys() // or it was a second tap on what closed the question
    }
    private var candidates = emptyList<String>()
    private var suggestions = emptyList<String>()
    private var wasLaidOut = false

    init {
        background = KeyboardBackground(look)
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS // as in KeyboardFrame: Android marked the candidates in grey
        val size = minOf(resources.getDimensionPixelSize(R.dimen.tool_size), look.barHeight)
        language.gravity = Gravity.CENTER
        language.background = GradientDrawable().apply {
            cornerRadius = size / 2f
            setColor(look.chip)
            if (look.outlineWidth > 0) setStroke(look.outlineWidth.roundToInt(), look.outline)
        }
        language.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        languageButton.addView(language, LayoutParams(size, size, Gravity.CENTER))
        languageButton.foreground = RippleDrawable(ColorStateList.valueOf(look.pressed), null, null).apply { radius = size / 2 }
        languageButton.contentDescription = context.getString(R.string.switch_language)
        languageButton.isHapticFeedbackEnabled = false // left to Feedback
        languageButton.setOnClickListener {
            feedback.press(it)
            onSwitchLanguage()
        }
        row.addView(languageButton, look.barHeight + 2 * resources.getDimensionPixelSize(R.dimen.tool_margin), look.barHeight)
        val middle = FrameLayout(context)
        hint.gravity = Gravity.CENTER_VERTICAL
        hint.setPadding(resources.getDimensionPixelSize(R.dimen.tool_margin), 0, 0, 0)
        middle.addView(hint, LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        middle.addView(bar, LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        row.addView(middle, LinearLayout.LayoutParams(0, look.barHeight, 1f))
        row.addView(keys, look.barHeight, look.barHeight)
        addView(row, LayoutParams.MATCH_PARENT, look.barHeight)
        addView(askBar, LayoutParams.MATCH_PARENT, look.barHeight) // over all of it, as a phone is narrow
        // The window says only after the first layout what is below, as for InputView
        val isUpright = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        val screen = context.getSystemService(WindowManager::class.java).currentWindowMetrics.windowInsets
        val last = if (isUpright) preferences.spaceBelow.first else 0
        setPadding(0, 0, 0, maxOf(screen.getInsetsIgnoringVisibility(IN_THE_WAY).bottom, last))
        show()
    }

    /** @param takesChinese whether the text field does */
    fun showLanguage(isChinese: Boolean, takesChinese: Boolean) {
        language.text = if (isChinese) "中" else "英"
        languageButton.stateDescription = context.getString(if (isChinese) R.string.chinese else R.string.english)
        hint.setText(if (takesChinese) R.string.hardware_hint else R.string.letters_only)
    }

    fun showMessage(message: String) {
        if (message.isNotEmpty()) suggestions = emptyList() // they would hide it
        bar.message = message
        if (candidates.isEmpty()) show()
    }

    /** Another candidate is marked, which the question would hide. */
    fun hideQuestion() {
        if (askBar.visibility == VISIBLE) askBar.hide()
    }

    fun showCandidates(candidates: List<String>) {
        hideQuestion() // the positions have changed
        this.candidates = candidates
        if (candidates.isNotEmpty()) suggestions = emptyList()
        show()
    }

    fun showSuggestions(suggestions: List<String>) {
        this.suggestions = suggestions
        show()
    }

    private fun show() {
        val suggests = candidates.isEmpty() && suggestions.isNotEmpty()
        bar.show(if (suggests) suggestions else candidates, hasFirst = !suggests)
        val isEmpty = candidates.isEmpty() && !suggests && bar.message.isEmpty()
        hint.visibility = if (isEmpty) VISIBLE else INVISIBLE
        bar.visibility = if (isEmpty) INVISIBLE else VISIBLE
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        var around = insets.getInsets(IN_THE_WAY).let { Insets.of(it.left, 0, it.right, it.bottom) }
        if (!wasLaidOut) around = Insets.max(around, Insets.of(0, 0, 0, paddingBottom))
        if (around != Insets.of(paddingLeft, 0, paddingRight, paddingBottom)) {
            setPadding(around.left, 0, around.right, around.bottom)
            post(::requestLayout) // or Android 14 keeps the window as high as it was
        }
        return insets
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        requestApplyInsets()
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        languageButton.logAsKey("BAR LANGUAGE")
        keys.logAsKey("BAR KEYS")
        if (!wasLaidOut) {
            wasLaidOut = true
            post(::requestApplyInsets) // now they are right
        }
    }

    private fun text(size: Float, color: Int) = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
        setTextColor(color)
        typeface = look.font
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
    }

    private companion object {
        /** Compared with the names on keys. */
        const val HINT_SIZE = 0.9f

        val IN_THE_WAY = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
    }
}
