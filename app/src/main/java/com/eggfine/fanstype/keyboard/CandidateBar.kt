package com.eggfine.fanstype.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.WindowInsets
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.eggfine.fanstype.R

/** The row above the keys: candidates that scroll sideways, or a message while there are none. */
@SuppressLint("ViewConstructor") // Created in code by the service only
class CandidateBar(context: Context) : HorizontalScrollView(context) {
    var onSelect: (Int) -> Unit = {}

    /** Asked for the candidates from this position on when the user scrolls towards the end. */
    var onMore: (Int) -> List<String> = { emptyList() }

    /** Shown while there are no candidates. */
    var message = ""
        set(value) {
            field = value
            if (count == 0) show(emptyList())
        }

    private val row = LinearLayout(context)
    private var count = 0
    private var complete = true

    private val textColor = context.getColor(R.color.keyboard_text)
    private val firstColor = context.getColor(R.color.candidate_first)
    private val barHeight = resources.getDimensionPixelSize(R.dimen.candidate_bar_height)
    private val padding = resources.getDimensionPixelSize(R.dimen.candidate_padding)
    private val textSize = resources.getDimension(R.dimen.candidate_text_size)
    private val messageSize = resources.getDimension(R.dimen.keyboard_label_size)

    init {
        setBackgroundColor(context.getColor(R.color.keyboard_background))
        isHorizontalScrollBarEnabled = false
        isFillViewport = true
        addView(row, LayoutParams(LayoutParams.WRAP_CONTENT, barHeight))
    }

    fun show(candidates: List<String>) {
        count = 0
        complete = candidates.isEmpty()
        append(candidates)
        if (candidates.isEmpty() && message.isNotEmpty()) {
            cell(0).apply {
                text = message
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, messageSize)
                setTextColor(textColor)
                isEnabled = false
                visibility = VISIBLE
            }
        }
        scrollTo(0, 0)
    }

    private fun append(candidates: List<String>) {
        for (candidate in candidates) {
            cell(count).apply {
                text = candidate
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, this@CandidateBar.textSize)
                setTextColor(if (count == 0) firstColor else textColor)
                isEnabled = true
                visibility = VISIBLE
            }
            count++
        }
        // Kept for the next word instead of being created again for every key
        for (i in count until row.childCount) row.getChildAt(i).visibility = GONE
    }

    private fun cell(index: Int): TextView =
        row.getChildAt(index) as TextView? ?: TextView(context).also { cell ->
            cell.gravity = Gravity.CENTER
            cell.isSingleLine = true
            cell.minWidth = barHeight
            cell.setPadding(padding, 0, padding, 0)
            val background = context.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
            cell.background = background.getDrawable(0)
            background.recycle()
            cell.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onSelect(index)
            }
            row.addView(cell, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        }

    override fun onScrollChanged(left: Int, top: Int, oldLeft: Int, oldTop: Int) {
        super.onScrollChanged(left, top, oldLeft, oldTop)
        loadMore()
    }

    /** Keeps a screenful of candidates ready beyond the right edge. */
    private fun loadMore() {
        if (complete || scrollX + 2 * width < row.width) return
        val more = onMore(count)
        complete = more.isEmpty()
        append(more)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (!complete && 2 * width >= row.width) post(::loadMore) // a wide screen may not need to scroll at all
        // Positions only, never what is typed: for tools/smoke-test.sh, like the keys in KeyboardView
        if (count == 0 || !Log.isLoggable(KeyboardView.TAG, Log.DEBUG)) return
        val origin = IntArray(2).also(::getLocationOnScreen)
        for (i in 0 until count) {
            val cell = row.getChildAt(i)
            val x = origin[0] + paddingLeft + (cell.left + cell.right) / 2 - scrollX
            if (x < origin[0] + width) Log.d(KeyboardView.TAG, "key CANDIDATE $i $x ${origin[1] + height / 2}")
        }
    }

    override fun onApplyWindowInsets(windowInsets: WindowInsets): WindowInsets {
        // Beside a cutout in landscape, like the keys
        val bars = windowInsets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        setPadding(bars.left, 0, bars.right, 0)
        return windowInsets
    }
}
