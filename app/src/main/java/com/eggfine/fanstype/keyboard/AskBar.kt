package com.eggfine.fanstype.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Look
import com.eggfine.fanstype.engine.Pin

/** Covers the candidate bar to ask what to do with a word, or to offer back the text that was cleared. */
@SuppressLint("ViewConstructor") // Created in code only
class AskBar(
    context: Context,
    look: Look,
    private val feedback: Feedback,
    /** The candidates are covered, or visible again. */
    private val onCover: (Boolean) -> Unit,
) : LinearLayout(context) {
    private val padding = resources.getDimensionPixelSize(R.dimen.candidate_padding)
    private val question = label(look.text)
    private val yes = button(look.first)
    private val forget = button(look.text)
    private val no = button(look.text)

    /** What tools/smoke-test.sh knows the first button by. */
    private var name = ""

    init {
        setBackgroundColor(look.background)
        isClickable = true // touches must not reach the candidates behind
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        addView(question, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        addView(yes, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        addView(forget, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        addView(no, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        forget.setText(R.string.forget)
        visibility = GONE
    }

    /**
     * What to do with the candidate [word], which the user holds. Returns whether there is anything.
     *
     * @param pin how it is fixed to the first place, or would be: null for what is no word
     * @param onForget null for a word that was not learned
     */
    fun askAbout(word: String, pin: Pin?, isPinned: Boolean, onPin: (Pin) -> Unit, onForget: (() -> Unit)?): Boolean {
        when {
            pin != null -> offerToPin(pin, isPinned, { onPin(pin) }, onForget)
            onForget != null -> askToForget(word, onForget)
            else -> return false
        }
        return true
    }

    private fun offerToPin(pin: Pin, isPinned: Boolean, onPin: () -> Unit, onForget: (() -> Unit)?) {
        val text = context.getString(R.string.word_with_pinyin, pin.text, pin.pinyin)
        ask(if (isPinned) "UNPIN" else "PIN", text, if (isPinned) R.string.unpin else R.string.pin_first, R.string.close) { if (it) onPin() }
        question.ellipsize = TextUtils.TruncateAt.END // the word matters more than its Pinyin
        if (onForget != null) {
            forget.visibility = VISIBLE
            forget.onTap {
                hide()
                onForget()
            }
        }
        feedback.hold(this)
    }

    private fun askToForget(word: String, onForget: () -> Unit) {
        ask("FORGET", context.getString(R.string.forget_question, word), R.string.forget, R.string.keep) { if (it) onForget() }
        feedback.hold(this)
    }

    /**
     * @param count how many characters were cleared
     * @param onAnswer whether the user wants them back
     */
    fun offerBack(count: Int, onAnswer: (Boolean) -> Unit) =
        ask("RESTORE", resources.getQuantityString(R.plurals.cleared, count, count), R.string.restore, R.string.close, onAnswer)

    private fun ask(name: String, text: String, yesText: Int, noText: Int, onAnswer: (Boolean) -> Unit) {
        this.name = name
        question.text = text
        question.ellipsize = TextUtils.TruncateAt.MIDDLE
        yes.setText(yesText)
        yes.onTap {
            hide()
            onAnswer(true)
        }
        forget.visibility = GONE
        no.setText(noText)
        no.onTap {
            hide()
            onAnswer(false)
        }
        visibility = VISIBLE
        onCover(true)
    }

    fun hide() {
        visibility = GONE
        onCover(false)
    }

    private fun label(color: Int) = TextView(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        isSingleLine = true
        setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(R.dimen.keyboard_label_size))
        setTextColor(color)
        setPadding(this@AskBar.padding, 0, this@AskBar.padding, 0)
    }

    private fun button(color: Int) = label(color).apply { background = context.selectableBackground() }

    private fun TextView.onTap(action: () -> Unit) = setOnClickListener {
        feedback.press(it)
        action()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (visibility != VISIBLE) return
        yes.logAsKey(name)
        if (forget.visibility == VISIBLE) forget.logAsKey("FORGET")
    }
}
