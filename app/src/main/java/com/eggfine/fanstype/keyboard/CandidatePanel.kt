package com.eggfine.fanstype.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Paint
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.eggfine.fanstype.R
import com.eggfine.fanstype.engine.InputEngine
import kotlin.math.ceil

/** All candidates in rows that scroll, in place of the bar and the keys. */
@SuppressLint("ViewConstructor") // Created in code by InputView only
class CandidatePanel(
    context: Context,
    private val onSelect: (Int) -> Unit,
    /** As in [CandidateBar]. */
    private val onHold: (Int, String) -> Boolean,
    private val onMore: (Int, Int) -> List<String>,
    onBackspace: () -> Unit,
    onCollapse: () -> Unit,
    private val feedback: Feedback,
) : LinearLayout(context) {
    private val candidates = ArrayList<String>()
    private val rows = ArrayList<IntRange>()
    private var complete = true
    private var columns = 0
    private var columnWidth = 0f

    private val textColor = context.getColor(R.color.keyboard_text)
    private val firstColor = context.getColor(R.color.candidate_first)
    private val rowHeight = resources.getDimensionPixelSize(R.dimen.candidate_bar_height)
    private val minColumnWidth = resources.getDimensionPixelSize(R.dimen.candidate_column_width)
    private val cellPadding = resources.getDimensionPixelSize(R.dimen.candidate_panel_padding)
    private val candidateSize = resources.getDimension(R.dimen.candidate_text_size)
    private val paint = Paint().apply { textSize = candidateSize }

    private val list = ListView(context).apply {
        divider = null
        adapter = Rows()
        selector = context.getDrawable(android.R.color.transparent) // the cells show the touch, not the rows
    }
    private val loadMore = Runnable {
        val more = onMore(candidates.size, 2 * InputEngine.FIRST_CANDIDATES)
        complete = more.isEmpty()
        append(more)
    }

    init {
        setBackgroundColor(context.getColor(R.color.keyboard_background))
        isClickable = true // touches must not reach the keys behind
        addView(list, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        val buttons = LinearLayout(context)
        buttons.orientation = VERTICAL
        val collapse = panelButton(context, R.drawable.ic_expand, R.string.hide_all_candidates, feedback, onClick = onCollapse)
        collapse.rotation = 180f
        buttons.addView(collapse, rowHeight, rowHeight)
        val backspace =
            panelButton(context, R.drawable.ic_backspace, R.string.backspace, feedback, KeyAction.BACKSPACE, onBackspace)
        buttons.addView(backspace, rowHeight, rowHeight)
        addView(buttons, rowHeight, LayoutParams.MATCH_PARENT)
    }

    fun show(candidates: List<String>) {
        this.candidates.clear()
        rows.clear()
        complete = false
        append(candidates)
        list.setSelection(0)
    }

    private fun append(more: List<String>) {
        candidates += more
        if (columns == 0) return
        // The last row may have room for the first of the new ones
        val from = rows.removeLastOrNull()?.first ?: 0
        val spans = candidates.subList(from, candidates.size)
            .map { ceil((paint.measureText(it) + 2 * cellPadding) / columnWidth).toInt().coerceIn(1, columns) }
        packRows(spans, columns).mapTo(rows) { it.first + from..it.last + from }
        (list.adapter as Rows).notifyDataSetChanged()
    }

    /** Measured by [InputView] even while hidden, so the width is known before the first candidate is shown. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight - rowHeight
        val newColumns = (width / minColumnWidth).coerceAtLeast(1)
        if (newColumns != columns || columnWidth != width.toFloat() / newColumns) {
            columns = newColumns
            columnWidth = width.toFloat() / newColumns
            rows.clear()
            append(emptyList())
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        for (i in 0 until list.childCount) {
            val row = list.getChildAt(i) as LinearLayout
            if (row.top < 0 || row.bottom > list.height) continue
            val visible = rows.getOrNull(list.firstVisiblePosition + i) ?: continue
            visible.forEachIndexed { cell, index -> row.getChildAt(cell)?.logAsKey("PANEL $index") }
        }
    }

    private inner class Rows : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(position: Int) = rows[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun areAllItemsEnabled() = false
        override fun isEnabled(position: Int) = false

        override fun getView(position: Int, reused: View?, parent: ViewGroup): View {
            if (!complete && position >= rows.size - ROWS_AHEAD) {
                removeCallbacks(loadMore)
                post(loadMore)
            }
            val row = reused as LinearLayout? ?: LinearLayout(context).apply {
                layoutParams = android.widget.AbsListView.LayoutParams(LayoutParams.MATCH_PARENT, rowHeight)
            }
            row.weightSum = columns.toFloat()
            val indices = rows[position]
            indices.forEachIndexed { cell, index -> bind(row, cell, index) }
            for (cell in indices.count() until row.childCount) row.getChildAt(cell).visibility = GONE
            return row
        }

        private fun bind(row: LinearLayout, cell: Int, index: Int) {
            val view = row.getChildAt(cell) as TextView? ?: TextView(context).apply {
                gravity = Gravity.CENTER
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
                setTextSize(TypedValue.COMPLEX_UNIT_PX, candidateSize)
                background = context.selectableBackground()
                isHapticFeedbackEnabled = false // left to Feedback
                row.addView(this, LayoutParams(0, LayoutParams.MATCH_PARENT))
            }
            val text = candidates[index]
            view.text = text
            view.setTextColor(if (index == 0) firstColor else textColor)
            view.visibility = VISIBLE
            (view.layoutParams as LayoutParams).weight =
                ceil((paint.measureText(text) + 2 * cellPadding) / columnWidth).coerceIn(1f, columns.toFloat())
            view.requestLayout()
            view.setOnClickListener {
                feedback.press(it)
                onSelect(index)
            }
            view.setOnLongClickListener { onHold(index, text) }
        }
    }

    private companion object {
        /** How many rows before the end more candidates are fetched. */
        const val ROWS_AHEAD = 4
    }
}

/** Fills rows of [columns] with items that are [spans] columns wide, in order. Returns the items of each row. */
internal fun packRows(spans: List<Int>, columns: Int): List<IntRange> {
    val rows = ArrayList<IntRange>()
    var first = 0
    var used = 0
    for ((index, span) in spans.withIndex()) {
        if (used + span > columns && index > first) {
            rows += first until index
            first = index
            used = 0
        }
        used += span
    }
    if (first < spans.size) rows += first until spans.size
    return rows
}
