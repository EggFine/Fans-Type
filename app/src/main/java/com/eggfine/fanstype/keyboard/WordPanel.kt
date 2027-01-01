package com.eggfine.fanstype.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.InsetDrawable
import android.icu.text.BreakIterator
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Look
import com.eggfine.fanstype.settings.Words
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/** The words of a copied text, to type only those that are wanted. A tap marks one, sliding sideways marks all on the way. */
@SuppressLint("ViewConstructor") // Created in code by ClipPanel only
internal class WordPanel(
    context: Context,
    private val look: Look,
    onBack: () -> Unit,
    onType: (String) -> Unit,
    private val feedback: Feedback,
) : LinearLayout(context) {
    private var words = Words("", ::wordBoundaries)
    private var marked = emptySet<Int>()

    /** The words that stand beside each other, as far as there is room. A list makes views only for those on screen: a long text has thousands. */
    private var lines = emptyList<IntRange>()
    private var brokenFor = 0
    private val padding = resources.getDimensionPixelSize(R.dimen.candidate_panel_padding)
    private val list = Lines()
    private val paint = label().paint
    private val back = panelButton(context, look, R.drawable.ic_left, R.string.back, feedback, onClick = onBack)
    private val all = button { mark(if (marked.size == words.size) emptySet() else words.indices.toSet()) }
    private val type = button { onType(words.join(marked)) }

    init {
        orientation = VERTICAL
        list.divider = null
        list.selector = context.getDrawable(android.R.color.transparent) // the words show the touch
        addView(list, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        type.setText(R.string.words_type)
        val buttons = LinearLayout(context)
        buttons.addView(back, look.barHeight, LayoutParams.MATCH_PARENT)
        buttons.addView(all, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        buttons.addView(type, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        addView(buttons, LayoutParams.MATCH_PARENT, look.barHeight)
    }

    fun open(text: String) {
        words = Words(text, ::wordBoundaries)
        brokenFor = 0
        list.adapter = Rows() // a new one, as the list would otherwise stay where it was scrolled to
        mark(emptySet())
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        if (width != brokenFor) {
            brokenFor = width
            lines = linesOf(width)
            (list.adapter as Rows?)?.notifyDataSetChanged()
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        if (!isShown) return
        back.logAsKey("WORDS BACK")
        all.logAsKey("WORDS ALL")
        type.logAsKey("WORDS TYPE")
    }

    private fun linesOf(width: Int): List<IntRange> {
        val lines = ArrayList<IntRange>()
        var used = width
        for (index in words.indices) {
            val wide = widthOf(index)
            if (used + wide > width) {
                lines += index..index
                used = 0
            } else {
                lines[lines.lastIndex] = lines.last().first..index
            }
            used += wide
        }
        return lines
    }

    private fun widthOf(index: Int) =
        ceil(paint.measureText(words[index]) + 2 * (padding + look.gapX)).toInt().coerceAtLeast(look.barHeight * 3 / 4).coerceAtMost(brokenFor)

    private fun mark(new: Set<Int>) {
        marked = new
        for (i in 0 until list.childCount) (list.getChildAt(i) as Line).showMarks()
        all.setText(if (marked.size == words.size) R.string.words_none else R.string.key_select_all)
        type.isEnabled = marked.isNotEmpty()
    }

    private fun label() = TextView(context).apply {
        gravity = Gravity.CENTER
        isSingleLine = true
        setTextSize(TypedValue.COMPLEX_UNIT_PX, look.labelSize)
        typeface = look.font
        isHapticFeedbackEnabled = false // left to Feedback
    }

    private fun button(action: () -> Unit) = label().apply {
        setTextColor(ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()), intArrayOf(look.hint, look.first)))
        background = context.selectableBackground()
        setOnClickListener {
            feedback.press(it)
            action()
        }
    }

    private inner class Rows : BaseAdapter() {
        override fun getCount() = lines.size
        override fun getItem(position: Int) = lines[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun areAllItemsEnabled() = false
        override fun isEnabled(position: Int) = false
        override fun getView(position: Int, reused: View?, parent: ViewGroup) = (reused as Line? ?: Line()).also { it.show(lines[position]) }
    }

    /** Scrolls when the finger moves up or down, and marks words when it moves sideways. */
    private inner class Lines : ListView(context) {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f

        /** Where the finger began to slide, and what was marked then. */
        private var slidFrom: Int? = null
        private var before = emptySet<Int>()

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            super.onLayout(changed, l, t, r, b)
            for (i in 0 until childCount) (getChildAt(i) as Line).log()
        }

        override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                downX = event.x
                downY = event.y
                slidFrom = null
            } else if (event.actionMasked == MotionEvent.ACTION_MOVE && abs(event.x - downX) > maxOf(slop.toFloat(), abs(event.y - downY))) {
                slidFrom = wordAt(downX, downY)
                before = marked
                if (slidFrom != null) return true.also { slideTo(event) }
            }
            return super.onInterceptTouchEvent(event)
        }

        @SuppressLint("ClickableViewAccessibility") // the words themselves can be clicked
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (slidFrom == null) return super.onTouchEvent(event)
            if (event.actionMasked == MotionEvent.ACTION_MOVE) slideTo(event)
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) slidFrom = null
            return true
        }

        /** All in between become what the first one was not. */
        private fun slideTo(event: MotionEvent) {
            val from = slidFrom ?: return
            val to = wordAt(event.x, event.y) ?: return
            val between = minOf(from, to)..maxOf(from, to)
            val new = if (from in before) before - between else before + between
            if (new == marked) return
            feedback.press(this)
            mark(new)
        }

        private fun wordAt(x: Float, y: Float) =
            (0 until childCount).map { getChildAt(it) as Line }.firstOrNull { y >= it.top && y < it.bottom }?.wordAt(x)
    }

    private inner class Line : LinearLayout(context) {
        private var shown = IntRange.EMPTY

        init {
            layoutParams = AbsListView.LayoutParams(AbsListView.LayoutParams.MATCH_PARENT, (look.barHeight * LINE_HEIGHT).toInt())
        }

        fun show(line: IntRange) {
            shown = line
            while (childCount < line.count()) addView(word(childCount), LayoutParams(0, LayoutParams.MATCH_PARENT))
            for (i in 0 until childCount) {
                val view = getChildAt(i) as TextView
                view.visibility = if (i < line.count()) VISIBLE else GONE
                if (i >= line.count()) continue
                view.text = words[line.first + i]
                view.layoutParams.width = widthOf(line.first + i)
            }
            requestLayout()
            showMarks()
        }

        fun showMarks() {
            for (i in 0 until shown.count()) {
                val view = getChildAt(i) as TextView
                val isMarked = shown.first + i in marked
                view.isSelected = isMarked
                view.setTextColor(if (isMarked) look.onFirst else look.text)
                view.background = InsetDrawable(look.keyShape(if (isMarked) look.first else look.key), look.gapX.roundToInt(), look.gapY.roundToInt(), look.gapX.roundToInt(), look.gapY.roundToInt())
            }
        }

        /** The last one that begins left of [x]. */
        fun wordAt(x: Float) = shown.first + (0 until shown.count()).last { it == 0 || getChildAt(it).left <= x }

        fun log() {
            for (i in 0 until shown.count()) getChildAt(i).logAsKey("WORD ${shown.first + i}")
        }

        private fun word(index: Int) = label().apply {
            ellipsize = TextUtils.TruncateAt.MIDDLE // a link can be longer than the line
            setOnClickListener {
                feedback.press(it)
                val word = shown.first + index
                mark(if (word in marked) marked - word else marked + word)
            }
        }
    }

    private companion object {
        /** Compared with the candidate bar. */
        const val LINE_HEIGHT = 0.8f
    }
}

/** Where words begin or end. Android has a dictionary of Chinese ones for that. */
internal fun wordBoundaries(text: String): List<Int> {
    val words = BreakIterator.getWordInstance(Locale.CHINA)
    words.setText(text)
    return generateSequence { words.next().takeIf { it != BreakIterator.DONE } }.toList()
}
