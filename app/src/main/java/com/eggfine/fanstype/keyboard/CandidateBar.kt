package com.eggfine.fanstype.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.text.TextUtils
import android.view.Gravity
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Look
import com.eggfine.fanstype.engine.InputEngine

/** The row above the keys: candidates that scroll sideways, or a message while there are none. */
@SuppressLint("ViewConstructor") // Created in code by InputView only
class CandidateBar(
    context: Context,
    private val look: Look,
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

    /** Whether a keyboard is connected to the phone: then the digits that choose the candidates are shown beside them. */
    var numbered = false
        set(value) {
            if (field != value) invalidate()
            field = value
        }

    private val cursor = CandidateCursor()
    private val digitPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val row = LinearLayout(context)
    private var count = 0
    private var complete = true
    private var hasFirst = true

    private val padding = resources.getDimensionPixelSize(R.dimen.candidate_padding)

    /** For the longest phrases of the user's own: the end of those is left out, or it would take many swipes to get past them. */
    private var phraseWidth = resources.displayMetrics.widthPixels * 2 / 3
    private val messageSize = resources.getDimension(R.dimen.keyboard_label_size)

    init {
        isHorizontalScrollBarEnabled = false
        isFillViewport = true
        addView(row, LayoutParams(LayoutParams.WRAP_CONTENT, look.barHeight))
    }

    /** @param hasFirst whether Space chooses the first one, which then stands out */
    fun show(candidates: List<String>, hasFirst: Boolean = true) {
        this.hasFirst = hasFirst
        count = 0
        complete = candidates.isEmpty()
        cursor.reset()
        append(candidates)
        if (candidates.isEmpty() && message.isNotEmpty()) {
            cell(0).apply {
                text = message
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, messageSize)
                setTextColor(look.text)
                maxWidth = Int.MAX_VALUE
                isEnabled = false
                visibility = VISIBLE
            }
        }
        scrollTo(0, 0)
    }

    private fun append(candidates: List<String>) {
        for (candidate in candidates) {
            cell(count).apply {
                text = candidate.take(MOST_SHOWN)
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, look.candidateSize)
                setTextColor(if (count == 0 && hasFirst) look.first else look.text)
                maxWidth = if (candidate.length > LONGEST_SENTENCE) phraseWidth else Int.MAX_VALUE
                // Spoken while typing, so that the user knows what the space bar will choose
                accessibilityLiveRegion = if (count == 0 && hasFirst) ACCESSIBILITY_LIVE_REGION_POLITE else ACCESSIBILITY_LIVE_REGION_NONE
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
            cell.minWidth = look.barHeight
            cell.ellipsize = TextUtils.TruncateAt.END
            cell.typeface = look.font
            cell.setPadding(padding, 0, padding, 0)
            cell.background = context.selectableBackground()
            cell.setOnClickListener {
                feedback.press(it)
                onSelect(index)
            }
            cell.isHapticFeedbackEnabled = false // left to Feedback
            cell.setOnLongClickListener { onHold(index, cell.text.toString()) }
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

    /** The bar of a floating keyboard is narrow, which is not known yet when it is filled for the first time. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        phraseWidth = minOf(resources.displayMetrics.widthPixels * 2 / 3, MeasureSpec.getSize(widthMeasureSpec))
        for (i in 0 until count) (row.getChildAt(i) as TextView).run { if (maxWidth != Int.MAX_VALUE && maxWidth != phraseWidth) maxWidth = phraseWidth }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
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

    /** The candidate that Space chooses. */
    val marked get() = cursor.marked

    /** See [CandidateCursor.hasTurned]. */
    val hasTurned get() = cursor.hasTurned

    /** The position of the candidate with this digit. Null when there is none. */
    fun withDigit(digit: Int) = (cursor.first + digit - 1).takeIf { digit <= countShown() && it < count }

    /** Marks another candidate. */
    fun move(steps: Int) {
        cursor.move(steps, count, countShown())
        showMarked()
    }

    /** The digits go on to the candidates that there was no room for, or back. */
    fun turn(isForward: Boolean) {
        cursor.turn(isForward, count, countShown())
        showMarked()
    }

    private fun showMarked() {
        for (i in 0 until count) {
            val cell = row.getChildAt(i) as TextView
            cell.setTextColor(if (i == cursor.marked) look.first else look.text)
            cell.accessibilityLiveRegion = if (i == cursor.marked) ACCESSIBILITY_LIVE_REGION_POLITE else ACCESSIBILITY_LIVE_REGION_NONE // spoken when it changes
        }
        scrollTo((0 until cursor.first).sumOf { row.getChildAt(it).measuredWidth }, 0)
        loadMore()
        invalidate()
    }

    /** How many candidates from the first digit on can be read to their end. The next ones get a digit once they do. */
    private fun countShown(): Int {
        if (row.isLayoutRequested) row.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.makeMeasureSpec(look.barHeight, MeasureSpec.EXACTLY))
        var room = width + padding / 2 // the space behind the last one may be cut
        for (i in 0 until minOf(DIGITS, count - cursor.first)) {
            room -= row.getChildAt(cursor.first + i).measuredWidth
            if (room < 0 && width > 0) return maxOf(i, 1)
        }
        return minOf(DIGITS, count - cursor.first).coerceAtLeast(1)
    }

    /** In the space in front of each candidate, so that nothing moves for them. */
    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (!numbered || !hasFirst || count == 0) return
        digitPaint.typeface = look.font
        digitPaint.textSize = messageSize * DIGIT_SIZE
        for (i in 0 until countShown()) {
            val cell = row.getChildAt(cursor.first + i) as TextView
            digitPaint.color = cell.currentTextColor
            canvas.drawText("${i + 1}", cell.left + padding - digitPaint.measureText("0") - digitPaint.textSize / 8, (cell.top + cell.baseline).toFloat(), digitPaint)
        }
    }

    private companion object {
        /** There is no digit for more. */
        const val DIGITS = 9

        /** Compared with the names on keys. */
        const val DIGIT_SIZE = 0.7f

        /** What is typed letter by letter has to be read to its end before it is chosen. */
        const val LONGEST_SENTENCE = 40

        /** A copied text can be much longer than what there is room for. */
        const val MOST_SHOWN = 200
    }
}
