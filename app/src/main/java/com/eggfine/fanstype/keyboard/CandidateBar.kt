package com.eggfine.fanstype.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.eggfine.fanstype.R
import com.eggfine.fanstype.engine.InputEngine

/** The row above the keys: candidates that scroll sideways, or a message while there are none. */
@SuppressLint("ViewConstructor") // Created in code by InputView only
class CandidateBar(
    context: Context,
    private val onSelect: (Int) -> Unit,
    /** The user holds a candidate. Returns whether that means something; if not, it is a slow tap. */
    private val onHold: (Int, String) -> Boolean,
    /** Asked for more candidates when the user scrolls towards the end. */
    private val onMore: (Int, Int) -> List<String>,
    private val feedback: Feedback,
) : HorizontalScrollView(context) {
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
            cell.background = context.selectableBackground()
            cell.setOnClickListener {
                feedback.press(it)
                onSelect(index)
            }
            cell.isHapticFeedbackEnabled = false // left to Feedback
            cell.setOnLongClickListener { onHold(index, cell.text.toString()) }
            // Spoken while typing, so that the user knows what the space bar will choose
            if (index == 0) cell.accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
            row.addView(cell, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        }

    override fun onScrollChanged(left: Int, top: Int, oldLeft: Int, oldTop: Int) {
        super.onScrollChanged(left, top, oldLeft, oldTop)
        loadMore()
    }

    /** Keeps a screenful of candidates ready beyond the right edge. */
    private fun loadMore() {
        if (complete || scrollX + 2 * width < row.width) return
        val more = onMore(count, InputEngine.FIRST_CANDIDATES)
        complete = more.isEmpty()
        append(more)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (!complete && 2 * width >= row.width) post(::loadMore) // a wide screen may not need to scroll at all
        for (i in 0 until count) {
            val cell = row.getChildAt(i)
            val x = paddingLeft + (cell.left + cell.right) / 2 - scrollX
            if (x < width) logAsKey("CANDIDATE $i", x)
        }
    }
}
