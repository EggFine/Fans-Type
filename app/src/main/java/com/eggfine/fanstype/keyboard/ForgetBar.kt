package com.eggfine.fanstype.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import com.eggfine.fanstype.R

/** Covers the candidate bar to ask whether to forget a learned word. */
@SuppressLint("ViewConstructor") // Created in code by InputView only
class ForgetBar(
    context: Context,
    private val feedback: Feedback,
    /** The candidates are covered, or visible again. */
    private val onCover: (Boolean) -> Unit,
) : LinearLayout(context) {
    private val padding = resources.getDimensionPixelSize(R.dimen.candidate_padding)
    private val question = label(R.color.keyboard_text)
    private val forget = button(R.string.forget, R.color.candidate_first)
    private val keep = button(R.string.keep, R.color.keyboard_text)

    init {
        setBackgroundColor(context.getColor(R.color.keyboard_background))
        isClickable = true // touches must not reach the candidates behind
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        question.ellipsize = TextUtils.TruncateAt.MIDDLE
        addView(question, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        addView(forget, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        addView(keep, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        visibility = GONE
    }

    fun ask(word: String, onForget: () -> Unit) {
        question.text = context.getString(R.string.forget_question, word)
        forget.onTap {
            hide()
            onForget()
        }
        keep.onTap(::hide)
        visibility = VISIBLE
        onCover(true)
        feedback.hold(this)
    }

    fun hide() {
        visibility = GONE
        onCover(false)
    }

    private fun label(color: Int) = TextView(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        isSingleLine = true
        setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(R.dimen.keyboard_label_size))
        setTextColor(context.getColor(color))
        setPadding(this@ForgetBar.padding, 0, this@ForgetBar.padding, 0)
    }

    private fun button(text: Int, color: Int) = label(color).apply {
        setText(text)
        background = context.selectableBackground()
    }

    private fun TextView.onTap(action: () -> Unit) = setOnClickListener {
        feedback.press(it)
        action()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (visibility == VISIBLE) forget.logAsKey("FORGET")
    }
}
