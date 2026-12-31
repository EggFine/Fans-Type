package com.eggfine.fanstype.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.StringRes
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Look

/** The groups of emoji. But for the first, in the order of assets/emoji.txt. */
private enum class EmojiPage(val icon: String, @param:StringRes val title: Int) {
    RECENT("🕘", R.string.emoji_recent),
    SMILEYS("😀", R.string.emoji_smileys),
    PEOPLE("👋", R.string.emoji_people),
    ANIMALS("🐻", R.string.emoji_animals),
    FOOD("🍔", R.string.emoji_food),
    TRAVEL("🚗", R.string.emoji_travel),
    ACTIVITIES("⚽", R.string.emoji_activities),
    OBJECTS("💡", R.string.emoji_objects),
    SYMBOLS("❤️", R.string.emoji_symbols),
    FLAGS("🏁", R.string.emoji_flags),
}

/** The groups in assets/emoji.txt. An emoji stands on a line of its own, together with what it is in each colour of skin. */
internal fun emojiGroups(file: String): List<List<List<String>>> =
    file.split(Regex("^# .*\n", RegexOption.MULTILINE)).drop(1).map { group -> group.lines().filter { it.isNotEmpty() }.map { it.split(' ') } }

/** All emoji the phone has, in place of the bar and the keys. Holding one offers its colours of skin. */
@SuppressLint("ViewConstructor") // Created in code by InputView only
class EmojiPanel(
    context: Context,
    private val look: Look,
    /** Those chosen last. */
    private val recent: () -> List<String>,
    private val onEmoji: (String) -> Unit,
    onBackspace: () -> Unit,
    onCollapse: () -> Unit,
    private val feedback: Feedback,
) : LinearLayout(context) {
    private val groups = emojiGroups(context.assets.open("emoji.txt").bufferedReader().use { it.readText() })
    private val shown = arrayOfNulls<List<List<String>>>(groups.size)
    private var emoji = emptyList<List<String>>()
    private val paint = Paint()
    private val emojiSize = resources.getDimension(R.dimen.emoji_size)

    private val tabs = LinearLayout(context)

    /** In place of the tabs while an emoji offers its colours. */
    private val skins = LinearLayout(context)
    private val grid = object : GridView(context) {
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            super.onLayout(changed, l, t, r, b)
            for (i in 0 until childCount) getChildAt(i).logAsKey("EMOJI ${firstVisiblePosition + i}")
        }
    }

    init {
        orientation = VERTICAL
        for (page in EmojiPage.entries) {
            val tab = cell(page.icon) { show(page) }
            tab.contentDescription = context.getString(page.title)
            tabs.addView(tab, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        }
        addView(tabs, LayoutParams.MATCH_PARENT, look.barHeight)
        addView(skins, LayoutParams.MATCH_PARENT, look.barHeight)
        grid.numColumns = GridView.AUTO_FIT
        grid.columnWidth = resources.getDimensionPixelSize(R.dimen.emoji_column_width)
        grid.selector = context.getDrawable(android.R.color.transparent) // the cells show the touch
        val row = LinearLayout(context)
        row.addView(grid, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        row.addView(sideButtons(context, look, feedback, onBackspace, onCollapse), look.barHeight, LayoutParams.MATCH_PARENT)
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    fun show() = show(if (recent().isEmpty()) EmojiPage.SMILEYS else EmojiPage.RECENT)

    private fun show(page: EmojiPage) {
        emoji = if (page == EmojiPage.RECENT) recent().map(::listOf) else groupOf(page.ordinal - 1)
        grid.adapter = Cells() // a new one, as the grid would otherwise stay where it was scrolled to
        for (i in 0 until tabs.childCount) {
            val tab = tabs.getChildAt(i)
            tab.isSelected = i == page.ordinal
            tab.background = if (tab.isSelected) GradientDrawable().apply { cornerRadius = look.radius; setColor(look.pressed) } else context.selectableBackground()
        }
        showSkins(emptyList())
    }

    /** The fonts of an older phone lack the latest ones. */
    private fun groupOf(index: Int) = shown[index] ?: groups[index].filter { paint.hasGlyph(it.first()) }.also { shown[index] = it }

    private fun showSkins(all: List<String>) {
        skins.removeAllViews()
        for (skin in all) {
            val choice = cell(skin) {
                showSkins(emptyList())
                onEmoji(skin)
            }
            skins.addView(choice, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        }
        if (all.isNotEmpty()) {
            val close = panelButton(context, look, R.drawable.ic_close, R.string.cancel, feedback) { showSkins(emptyList()) }
            skins.addView(close, look.barHeight, LayoutParams.MATCH_PARENT)
        }
        skins.visibility = if (all.isEmpty()) GONE else VISIBLE
        tabs.visibility = if (all.isEmpty()) VISIBLE else GONE
    }

    private fun cell(emoji: String, onClick: (View) -> Unit) = TextView(context).apply {
        text = emoji
        gravity = Gravity.CENTER
        includeFontPadding = false
        setTextSize(TypedValue.COMPLEX_UNIT_PX, emojiSize)
        setTextColor(look.text) // some are drawn like letters
        background = context.selectableBackground()
        isHapticFeedbackEnabled = false // left to Feedback
        setOnClickListener {
            feedback.press(it)
            onClick(it)
        }
    }

    private inner class Cells : BaseAdapter() {
        override fun getCount() = emoji.size
        override fun getItem(position: Int) = emoji[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, reused: View?, parent: ViewGroup): View {
            val all = emoji[position]
            val view = reused as TextView? ?: cell("") { onEmoji((it as TextView).text.toString()) }.apply {
                layoutParams = AbsListView.LayoutParams(AbsListView.LayoutParams.MATCH_PARENT, look.barHeight)
            }
            view.text = all.first()
            view.setOnLongClickListener {
                val skins = all.filter(paint::hasGlyph)
                if (skins.size > 1) {
                    feedback.hold(it)
                    showSkins(skins)
                }
                skins.size > 1
            }
            view.isLongClickable = all.size > 1
            return view
        }
    }
}
