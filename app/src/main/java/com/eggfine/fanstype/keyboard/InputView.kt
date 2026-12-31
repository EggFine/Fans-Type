package com.eggfine.fanstype.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import com.eggfine.fanstype.R

/** Everything the service shows: the candidate bar above the keys, and the panel with all candidates, which covers both. */
@SuppressLint("ViewConstructor") // Created in code by the service only
class InputView(
    context: Context,
    /** The user chose the candidate at this position. */
    onSelect: (Int) -> Unit,
    /** Asked for candidates beyond those shown: from which position on, and how many. */
    onMore: (Int, Int) -> List<String>,
    onBackspace: () -> Unit,
) : FrameLayout(context) {
    val keyboard = KeyboardView(context)
    private val bar = CandidateBar(context, onSelect, onMore)
    private val panel = CandidatePanel(context, onSelect, onMore, onBackspace, onCollapse = ::collapse)
    private val expand = panelButton(context, R.drawable.ic_expand, R.string.show_all_candidates) { showPanel() }
    private val barRow = LinearLayout(context)
    private val main = LinearLayout(context)
    private var candidates = emptyList<String>()

    init {
        val barHeight = resources.getDimensionPixelSize(R.dimen.candidate_bar_height)
        barRow.setBackgroundColor(context.getColor(R.color.keyboard_background))
        barRow.addView(bar, LinearLayout.LayoutParams(0, barHeight, 1f))
        barRow.addView(expand, barHeight, barHeight)
        main.orientation = LinearLayout.VERTICAL
        main.clipChildren = false // what a held key offers is drawn above it, for the first row over the bar
        main.addView(barRow, LinearLayout.LayoutParams.MATCH_PARENT, barHeight)
        main.addView(keyboard, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        addView(main, LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        addView(panel)
        collapse()
        showCandidates(emptyList())
    }

    /** @param message shown while there are no candidates */
    fun showMessage(message: String) {
        bar.message = message
    }

    fun showCandidates(candidates: List<String>) {
        this.candidates = candidates
        bar.show(candidates)
        expand.visibility = if (candidates.isEmpty()) GONE else VISIBLE
        when {
            candidates.isEmpty() -> collapse()
            panel.visibility == VISIBLE -> panel.show(candidates)
        }
    }

    private fun showPanel() {
        panel.show(candidates)
        panel.visibility = VISIBLE
    }

    fun collapse() {
        panel.visibility = GONE
    }

    /** The panel takes the size of what it covers. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        measureChild(main, widthMeasureSpec, heightMeasureSpec)
        setMeasuredDimension(main.measuredWidth, main.measuredHeight)
        panel.measure(
            MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.EXACTLY),
        )
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (expand.visibility == VISIBLE) expand.logAsKey("EXPAND")
    }

    override fun onApplyWindowInsets(windowInsets: WindowInsets): WindowInsets {
        // Beside a cutout in landscape, like the keys, which take care of themselves
        val bars = windowInsets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        barRow.setPadding(bars.left, 0, bars.right, 0)
        panel.setPadding(bars.left, 0, bars.right, bars.bottom)
        return windowInsets
    }
}

internal fun panelButton(context: Context, icon: Int, description: Int, onClick: () -> Unit) = ImageButton(context).apply {
    setImageResource(icon)
    contentDescription = context.getString(description)
    background = context.selectableBackground()
    setOnClickListener {
        it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        onClick()
    }
}

internal fun Context.selectableBackground() =
    obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground)).run { getDrawable(0).also { recycle() } }

/**
 * Tells tools/smoke-test.sh where to tap. Positions only, never what is typed. Turned on by
 * `setprop log.tag.FansType DEBUG`.
 */
internal fun View.logAsKey(name: String, x: Int = width / 2, y: Int = height / 2) {
    if (!Log.isLoggable(KeyboardView.TAG, Log.DEBUG)) return
    val origin = IntArray(2).also(::getLocationOnScreen)
    Log.d(KeyboardView.TAG, "key $name ${origin[0] + x} ${origin[1] + y}")
}
