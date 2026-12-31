package com.eggfine.fanstype.keyboard

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Look
import com.eggfine.fanstype.settings.Clip
import com.eggfine.fanstype.settings.Preferences
import com.eggfine.fanstype.settings.fresh
import kotlin.math.roundToInt

/** What the user has copied, in place of the bar and the keys. Until they want that, it asks them. */
@SuppressLint("ViewConstructor") // Created in code by InputView only
class ClipPanel(
    context: Context,
    private val look: Look,
    private val preferences: Preferences,
    private val onClip: (String) -> Unit,
    onBackspace: () -> Unit,
    onCollapse: () -> Unit,
    private val feedback: Feedback,
) : LinearLayout(context) {
    private var clips = emptyList<Clip>()
    private val padding = resources.getDimensionPixelSize(R.dimen.candidate_padding)
    private val message = label(look.text)
    private val turnOn = label(look.first).apply {
        setText(R.string.clips_turn_on)
        background = context.selectableBackground()
        setPadding(2 * this@ClipPanel.padding, this@ClipPanel.padding, 2 * this@ClipPanel.padding, this@ClipPanel.padding)
        setOnClickListener {
            feedback.press(it)
            preferences.keepsClips = true
            show()
        }
    }
    private val list = object : ListView(context) {
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            super.onLayout(changed, l, t, r, b)
            for (i in 0 until childCount) getChildAt(i).logAsKey("CLIP ${firstVisiblePosition + i}", x = padding)
        }
    }

    init {
        list.divider = null
        list.selector = context.getDrawable(android.R.color.transparent) // the rows show the touch
        list.adapter = Rows()
        val instead = LinearLayout(context)
        instead.orientation = VERTICAL
        instead.gravity = Gravity.CENTER
        instead.setPadding(padding, 0, padding, 0)
        instead.addView(message)
        instead.addView(turnOn, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        val content = FrameLayout(context)
        content.addView(list)
        content.addView(instead)
        addView(content, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        addView(sideButtons(context, look, feedback, onBackspace, onCollapse), look.barHeight, LayoutParams.MATCH_PARENT)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (turnOn.isShown) turnOn.logAsKey("CLIPS_ON")
    }

    fun open() {
        show()
        list.setSelection(0)
    }

    fun show() {
        // Whoever finds the phone can open the keyboard above the lock screen, too
        val isLocked = context.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        clips = if (isLocked) emptyList() else preferences.clips.fresh(System.currentTimeMillis()).sortedByDescending { it.isPinned }
        message.setText(if (isLocked) R.string.clips_locked else if (preferences.keepsClips) R.string.clips_none else R.string.clips_off)
        message.visibility = if (clips.isEmpty()) VISIBLE else GONE
        turnOn.visibility = if (isLocked || preferences.keepsClips) GONE else VISIBLE
        (list.adapter as Rows).notifyDataSetChanged()
    }

    private fun change(new: List<Clip>) {
        preferences.clips = new.fresh(System.currentTimeMillis())
        show()
    }

    private fun label(color: Int) = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, look.labelSize)
        setTextColor(color)
        typeface = look.font
    }

    private inner class Rows : BaseAdapter() {
        override fun getCount() = clips.size
        override fun getItem(position: Int) = clips[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun areAllItemsEnabled() = false
        override fun isEnabled(position: Int) = false
        override fun getView(position: Int, reused: View?, parent: ViewGroup) = (reused as Row? ?: Row()).also { it.show(clips[position]) }
    }

    private inner class Row : FrameLayout(context) {
        private val text = label(look.text)
        private val pin = button(R.drawable.ic_pin)
        private val remove = button(R.drawable.ic_close)

        init {
            layoutParams = AbsListView.LayoutParams(AbsListView.LayoutParams.MATCH_PARENT, AbsListView.LayoutParams.WRAP_CONTENT)
            setPadding(look.gapX.roundToInt(), look.gapY.roundToInt(), look.gapX.roundToInt(), look.gapY.roundToInt())
            val key = LinearLayout(context)
            key.gravity = Gravity.CENTER_VERTICAL
            key.background = GradientDrawable().apply {
                cornerRadius = look.radius
                setColor(look.key)
                if (look.outlineWidth > 0) setStroke(look.outlineWidth.roundToInt(), look.outline)
            }
            text.maxLines = 2
            text.ellipsize = TextUtils.TruncateAt.END
            text.gravity = Gravity.CENTER_VERTICAL
            text.minHeight = look.barHeight
            text.setPadding(padding, 0, padding, 0)
            text.background = context.selectableBackground()
            text.isHapticFeedbackEnabled = false // left to Feedback
            key.addView(text, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            key.addView(pin, look.barHeight, look.barHeight)
            key.addView(remove, look.barHeight, look.barHeight)
            addView(key, LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }

        fun show(clip: Clip) {
            text.text = clip.text.trim().take(SHOWN).replace(Regex("\\s+"), " ")
            text.onTap { onClip(clip.text) }
            pin.contentDescription = context.getString(if (clip.isPinned) R.string.unpin else R.string.pin)
            pin.imageTintList = ColorStateList.valueOf(if (clip.isPinned) look.first else look.hint)
            pin.onTap {
                // Unpinned it counts as copied just now, or an old one would be gone at once
                change(
                    if (clip.isPinned) listOf(Clip(clip.text, System.currentTimeMillis())) + preferences.clips.filter { it.text != clip.text }
                    else preferences.clips.map { if (it.text == clip.text) it.copy(isPinned = true) else it },
                )
            }
            remove.contentDescription = context.getString(R.string.remove)
            remove.onTap { change(preferences.clips.filter { it.text != clip.text }) }
        }

        private fun button(icon: Int) = ImageButton(context).apply {
            setImageResource(icon)
            imageTintList = ColorStateList.valueOf(look.hint)
            background = context.selectableBackground()
        }

        private fun View.onTap(action: () -> Unit) = setOnClickListener {
            feedback.press(it)
            action()
        }
    }

    private companion object {
        /** More does not fit on two lines. */
        const val SHOWN = 200
    }
}
