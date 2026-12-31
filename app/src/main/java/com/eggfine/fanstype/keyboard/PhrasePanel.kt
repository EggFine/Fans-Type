package com.eggfine.fanstype.keyboard

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Context
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Look
import com.eggfine.fanstype.engine.Phrase
import com.eggfine.fanstype.settings.Preferences
import kotlin.math.roundToInt

/** The phrases that the user has stored in the settings, to type one with a tap, and the way there to add more. */
@SuppressLint("ViewConstructor") // Created in code by Panels only
class PhrasePanel(
    context: Context,
    private val look: Look,
    private val preferences: Preferences,
    private val onPhrase: (String) -> Unit,
    private val onAdd: () -> Unit,
    private val feedback: Feedback,
) : LinearLayout(context) {
    private var phrases = emptyList<Phrase>()
    private val padding = resources.getDimensionPixelSize(R.dimen.candidate_padding)
    private val message = label(look.text)
    private val add = label(look.first).apply {
        setText(R.string.add_phrase)
        gravity = Gravity.CENTER
        background = context.selectableBackground()
        setPadding(2 * this@PhrasePanel.padding, 0, 2 * this@PhrasePanel.padding, 0)
        setOnClickListener {
            feedback.press(it)
            onAdd()
        }
    }
    private val list = object : ListView(context) {
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            super.onLayout(changed, l, t, r, b)
            for (i in 0 until childCount) getChildAt(i).logAsKey("PHRASE ${firstVisiblePosition + i}", x = padding)
        }
    }

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        list.divider = null
        list.selector = context.getDrawable(android.R.color.transparent) // the rows show the touch
        list.adapter = Rows()
        message.gravity = Gravity.CENTER
        message.setPadding(padding, padding, padding, 0)
        addView(list, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(message, LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        addView(add, LayoutParams.WRAP_CONTENT, look.barHeight)
    }

    fun open() {
        // Whoever finds the phone can open the keyboard above the lock screen, too
        val isLocked = context.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        phrases = if (isLocked) emptyList() else preferences.phrases
        message.setText(if (isLocked) R.string.phrases_locked else R.string.phrases_none)
        message.visibility = if (phrases.isEmpty()) VISIBLE else GONE
        list.visibility = if (phrases.isEmpty()) GONE else VISIBLE
        add.visibility = if (isLocked) GONE else VISIBLE
        (list.adapter as Rows).notifyDataSetChanged()
        list.setSelection(0)
    }

    private fun label(color: Int) = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, look.labelSize)
        setTextColor(color)
        typeface = look.font
    }

    private inner class Rows : BaseAdapter() {
        override fun getCount() = phrases.size
        override fun getItem(position: Int) = phrases[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun areAllItemsEnabled() = false
        override fun isEnabled(position: Int) = false
        override fun getView(position: Int, reused: View?, parent: ViewGroup) = (reused as Row? ?: Row()).also { it.show(phrases[position]) }
    }

    private inner class Row : FrameLayout(context) {
        private val text = label(look.text)
        private val shortcut = label(look.hint)

        init {
            layoutParams = AbsListView.LayoutParams(AbsListView.LayoutParams.MATCH_PARENT, AbsListView.LayoutParams.WRAP_CONTENT)
            text.maxLines = 2
            text.ellipsize = TextUtils.TruncateAt.END
            text.setPadding(padding, 0, padding, 0)
            shortcut.setPadding(0, 0, padding, 0)
            shortcut.isSingleLine = true
            val key = LinearLayout(context)
            key.gravity = Gravity.CENTER_VERTICAL
            key.minimumHeight = look.barHeight
            key.background = look.keyShape()
            key.foreground = context.selectableBackground()
            key.addView(text, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            key.addView(shortcut)
            setPadding(look.gapX.roundToInt(), look.gapY.roundToInt(), look.gapX.roundToInt(), look.gapY.roundToInt())
            addView(key, LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }

        fun show(phrase: Phrase) {
            text.text = phrase.text
            shortcut.text = phrase.shortcut
            (shortcut.parent as View).setOnClickListener {
                feedback.press(it)
                onPhrase(phrase.text)
            }
        }
    }
}
