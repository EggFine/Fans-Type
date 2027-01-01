package com.eggfine.fanstype.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DimenRes
import androidx.annotation.StringRes
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Look
import kotlin.math.roundToInt

/** The tab above a group. @property icon shown instead of the title */
class PickTab(@param:StringRes val title: Int, val icon: String? = null)

/**
 * What can be picked from a [PickPanel].
 * @property file in the assets, with a group for each of the [tabs] in their order
 * @property key what tools/smoke-test.sh knows the cells by
 */
enum class Picks(val file: String, val key: String, @param:DimenRes val columnWidth: Int, @param:DimenRes val size: Int, vararg val tabs: PickTab) {
    EMOJI(
        "emoji.txt", "EMOJI", R.dimen.emoji_column_width, R.dimen.emoji_size,
        PickTab(R.string.emoji_smileys, "😀"), PickTab(R.string.emoji_people, "👋"), PickTab(R.string.emoji_animals, "🐻"),
        PickTab(R.string.emoji_food, "🍔"), PickTab(R.string.emoji_travel, "🚗"), PickTab(R.string.emoji_activities, "⚽"),
        PickTab(R.string.emoji_objects, "💡"), PickTab(R.string.emoji_symbols, "❤️"), PickTab(R.string.emoji_flags, "🏁"),
    ),
    KAOMOJI(
        "kaomoji.txt", "FACE", R.dimen.kaomoji_column_width, R.dimen.keyboard_label_size,
        PickTab(R.string.face_happy), PickTab(R.string.face_love), PickTab(R.string.face_sad), PickTab(R.string.face_angry),
        PickTab(R.string.face_surprised), PickTab(R.string.face_speechless), PickTab(R.string.face_greeting), PickTab(R.string.face_animals),
    ),
    SIGNS(
        "signs.txt", "SIGN", R.dimen.sign_column_width, R.dimen.sign_size,
        PickTab(R.string.signs_chinese), PickTab(R.string.signs_english), PickTab(R.string.signs_maths), PickTab(R.string.signs_units),
        PickTab(R.string.signs_numbers), PickTab(R.string.signs_arrows), PickTab(R.string.signs_shapes), PickTab(R.string.signs_greek),
        PickTab(R.string.signs_russian), PickTab(R.string.signs_japanese), PickTab(R.string.signs_pinyin), PickTab(R.string.signs_bopomofo),
        PickTab(R.string.signs_frames), PickTab(R.string.signs_radicals),
    );

    /** The groups in the text of [file]: each thing with its variants, such as the colours of skin of an emoji. */
    internal fun groupsOf(text: String): List<List<List<String>>> =
        text.split(Regex("^# .*\n", RegexOption.MULTILINE)).drop(1).map { group ->
            val lines = group.lines().filter { it.isNotEmpty() }
            when (this) {
                EMOJI -> lines.map { it.split(' ') }
                KAOMOJI -> lines.map(::listOf) // there may be spaces in them
                SIGNS -> lines.flatMap { it.split(' ') }.map(::listOf)
            }
        }

    /** The fonts of an older phone lack the latest ones. */
    internal fun canShow(text: String, paint: Paint) =
        if (this == EMOJI) paint.hasGlyph(text) else text.codePoints().allMatch { it == ' '.code || paint.hasGlyph(Character.toString(it)) }
}

private const val PAIRS = "“” ‘’ （） 《》 〈〉 【】 「」 『』 〔〕 〖〗 ［］ ｛｝ () [] {} <> \"\" ''"

/** Whether this is an opening and a closing sign, between which the cursor should be. */
internal fun isPair(text: String) = text.length == 2 && text in PAIRS.split(' ')

/** Emoji, faces made of letters, or signs, in groups. Holding one offers its variants, where it has any. */
@SuppressLint("ViewConstructor") // Created in code by Panels only
class PickPanel(
    context: Context,
    private val look: Look,
    private val picks: Picks,
    /** Those chosen last. */
    private val recent: () -> List<String>,
    private val onPick: (String) -> Unit,
    private val feedback: Feedback,
) : LinearLayout(context) {
    private val groups = picks.groupsOf(context.assets.open(picks.file).bufferedReader().use { it.readText() })
    private val shown = arrayOfNulls<List<List<String>>>(groups.size)
    private var cells = emptyList<List<String>>()
    private val paint = Paint()
    private val size = resources.getDimension(picks.size)
    private val padding = resources.getDimensionPixelSize(R.dimen.candidate_panel_padding)

    private val tabs = LinearLayout(context)
    private val tabRow = HorizontalScrollView(context)

    /** In place of the tabs while an emoji offers its colours. */
    private val variants = LinearLayout(context)
    private val grid = object : GridView(context) {
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            super.onLayout(changed, l, t, r, b)
            for (i in 0 until childCount) getChildAt(i).logAsKey("${picks.key} ${firstVisiblePosition + i}")
        }
    }

    init {
        orientation = VERTICAL
        val rowHeight = (look.barHeight * TAB_HEIGHT).toInt()
        for ((index, tab) in (listOf(PickTab(R.string.recent, if (picks == Picks.EMOJI) "🕘" else null)) + picks.tabs).withIndex()) {
            val view = if (tab.icon == null) tabOf(context, look, tab.title, feedback) { show(index) } else cell(tab.icon) { show(index) }
            view.contentDescription = context.getString(if (index == 0) R.string.emoji_recent else tab.title)
            tabs.addView(view, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, 1f))
        }
        tabRow.isHorizontalScrollBarEnabled = false
        tabRow.isFillViewport = true
        tabRow.addView(tabs, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        addView(tabRow, LayoutParams.MATCH_PARENT, rowHeight)
        addView(variants, LayoutParams.MATCH_PARENT, rowHeight)
        grid.numColumns = GridView.AUTO_FIT
        grid.columnWidth = resources.getDimensionPixelSize(picks.columnWidth)
        grid.selector = context.getDrawable(android.R.color.transparent) // the cells show the touch
        addView(grid, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    fun show() = show(if (recent().isEmpty()) 1 else 0)

    /** @param tab 0 for those chosen last */
    private fun show(tab: Int) {
        cells = if (tab == 0) recent().map(::listOf) else groupOf(tab - 1)
        grid.adapter = Cells() // a new one, as the grid would otherwise stay where it was scrolled to
        tabs.select(tab, look)
        tabRow.reveal(tabs.getChildAt(tab))
        showVariants(emptyList())
    }

    private fun groupOf(index: Int) = shown[index] ?: groups[index].filter { picks.canShow(it.first(), paint) }.also { shown[index] = it }

    private fun showVariants(all: List<String>) {
        variants.removeAllViews()
        for (variant in all) {
            val choice = cell(variant) {
                showVariants(emptyList())
                onPick(variant)
            }
            variants.addView(choice, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        }
        if (all.isNotEmpty()) {
            val close = panelButton(context, look, R.drawable.ic_close, R.string.cancel, feedback) { showVariants(emptyList()) }
            variants.addView(close, look.barHeight, LayoutParams.MATCH_PARENT)
        }
        variants.visibility = if (all.isEmpty()) GONE else VISIBLE
        tabRow.visibility = if (all.isEmpty()) VISIBLE else GONE
    }

    private fun cell(label: String, onClick: (View) -> Unit) = TextView(context).apply {
        text = label
        gravity = Gravity.CENTER
        includeFontPadding = false
        isSingleLine = true
        setTextSize(TypedValue.COMPLEX_UNIT_PX, this@PickPanel.size)
        setTextColor(look.text) // some emoji are drawn like letters
        background = context.selectableBackground()
        isHapticFeedbackEnabled = false // left to Feedback
        setOnClickListener {
            feedback.press(it)
            onClick(it)
        }
    }

    private inner class Cells : BaseAdapter() {
        override fun getCount() = cells.size
        override fun getItem(position: Int) = cells[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, reused: View?, parent: ViewGroup): View {
            val all = cells[position]
            val view = reused as TextView? ?: cell("") { onPick((it as TextView).text.toString()) }.apply {
                layoutParams = AbsListView.LayoutParams(AbsListView.LayoutParams.MATCH_PARENT, (look.barHeight * CELL_HEIGHT).toInt())
            }
            view.text = all.first()
            if (picks != Picks.EMOJI) {
                // The widest get smaller, so that their ends can be seen
                view.paint.textSize = size
                val room = (grid.columnWidth - padding).toFloat()
                view.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * minOf(1f, room / view.paint.measureText(all.first()).coerceAtLeast(1f)))
            }
            view.setOnLongClickListener {
                val others = all.filter { picks.canShow(it, paint) }
                if (others.size > 1) {
                    feedback.hold(it)
                    showVariants(others)
                }
                others.size > 1
            }
            view.isLongClickable = all.size > 1
            return view
        }
    }

    private companion object {
        /** Compared with the candidate bar: there are two rows of tabs above the cells. */
        const val TAB_HEIGHT = 0.8f
        const val CELL_HEIGHT = 0.9f
    }
}

/** One of a row of tabs with names. */
internal fun tabOf(context: Context, look: Look, @StringRes title: Int, feedback: Feedback, onClick: () -> Unit) = TextView(context).apply {
    setText(title)
    gravity = Gravity.CENTER
    isSingleLine = true
    typeface = look.font
    setTextSize(TypedValue.COMPLEX_UNIT_PX, look.labelSize)
    setTextColor(look.text)
    val padding = resources.getDimensionPixelSize(R.dimen.tab_padding)
    setPadding(padding, 0, padding, 0)
    isHapticFeedbackEnabled = false // left to Feedback
    setOnClickListener {
        feedback.press(it)
        onClick()
    }
}

/** Marks the tab at [index]. */
internal fun ViewGroup.select(index: Int, look: Look) {
    for (i in 0 until childCount) {
        val tab = getChildAt(i)
        tab.isSelected = i == index
        val padding = tab.paddingLeft
        // Apart from the row above or below, which has one as well
        val gap = look.gapY.roundToInt()
        // A picture is narrower than its share of the row
        val side = if (tab is ImageButton) resources.getDimensionPixelSize(R.dimen.tab_padding) else 0
        tab.background = if (tab.isSelected) InsetDrawable(look.tabShape(), side, gap, side, gap) else context.selectableBackground()
        tab.setPadding(padding, 0, padding, 0) // the background has brought its own
    }
}

private fun Look.tabShape() = GradientDrawable().apply {
    cornerRadius = radius
    setColor(pressed)
}

/** Scrolls until [tab] can be seen, with a part of its neighbours. */
internal fun HorizontalScrollView.reveal(tab: View) = post {
    val margin = tab.width / 2
    if (tab.left - margin < scrollX) smoothScrollTo(tab.left - margin, 0)
    else if (tab.right + margin > scrollX + width) smoothScrollTo(tab.right + margin - width, 0)
}
