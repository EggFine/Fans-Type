package com.eggfine.fanstype.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.StateListDrawable
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.StringRes
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Look
import kotlin.math.roundToInt

/**
 * What the [EditPanel] does with the text.
 * @property label what is written on the button
 * @property title what a screen reader calls it
 */
enum class EditAction(@param:StringRes val label: Int, @param:StringRes val title: Int = label, val repeats: Boolean = false) {
    LINE_START(R.string.edit_line_start), UP(R.string.edit_up, R.string.cursor_up, true), LINE_END(R.string.edit_line_end),
    SELECT_ALL(R.string.key_select_all), COPY(R.string.key_copy),
    LEFT(R.string.key_left, R.string.cursor_left, true), SELECT(R.string.edit_select), RIGHT(R.string.key_right, R.string.cursor_right, true),
    CUT(R.string.key_cut), PASTE(R.string.key_paste),
    TEXT_START(R.string.edit_text_start), DOWN(R.string.edit_down, R.string.cursor_down, true), TEXT_END(R.string.edit_text_end),
    UNDO(R.string.key_undo), REDO(R.string.edit_redo);

    /** Whether it takes the cursor somewhere, and the end of the selection with it. */
    val moves get() = this in setOf(LINE_START, UP, LINE_END, LEFT, RIGHT, TEXT_START, DOWN, TEXT_END)
}

/** Arrows for the cursor with what can be done to a selection beside them. */
@SuppressLint("ViewConstructor") // Created in code by Panels only
class EditPanel(
    context: Context,
    private val look: Look,
    /** What to do, and whether the cursor should take the end of the selection along. */
    private val onEdit: (EditAction, Boolean) -> Unit,
    feedback: Feedback,
) : LinearLayout(context) {
    private val buttons = EditAction.entries.associateWith { action ->
        TextView(context).apply {
            setText(action.label)
            contentDescription = context.getString(action.title)
            gravity = Gravity.CENTER
            maxLines = 2 // on a narrow screen, where the names are longer than in Chinese
            includeFontPadding = false
            typeface = look.font
            setTextSize(TypedValue.COMPLEX_UNIT_PX, if (action.repeats) look.letterSize else look.labelSize)
            setTextColor(look.text)
            background = keyBackground(if (action.moves || action == EditAction.SELECT) look.key else look.special)
            isHapticFeedbackEnabled = false // left to Feedback
            if (action.repeats) {
                actsWhileHeld({ feedback.press(it) }) { onEdit(action, selects) }
            } else {
                setOnClickListener {
                    feedback.press(it)
                    press(action)
                }
            }
        }
    }

    /** Whether moving the cursor selects the text it passes. */
    private var selects = false
        set(value) {
            field = value
            buttons.getValue(EditAction.SELECT).isSelected = value
        }

    init {
        orientation = VERTICAL
        for (row in EditAction.entries.chunked(COLUMNS)) {
            val line = LinearLayout(context)
            for (action in row) line.addView(buttons.getValue(action), LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
            addView(line, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        }
    }

    fun show() {
        selects = false
    }

    private fun press(action: EditAction) {
        if (action == EditAction.SELECT) {
            selects = !selects
            return
        }
        onEdit(action, selects)
        if (!action.moves) selects = false // there is a new selection now, or none
    }

    private fun keyBackground(color: Int): Drawable {
        val states = StateListDrawable()
        states.addState(intArrayOf(android.R.attr.state_pressed), look.keyShape(look.pressed))
        states.addState(intArrayOf(android.R.attr.state_selected), look.keyShape(look.pressed))
        states.addState(intArrayOf(), look.keyShape(color))
        return InsetDrawable(states, look.gapX.roundToInt(), look.gapY.roundToInt(), look.gapX.roundToInt(), look.gapY.roundToInt())
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        for ((action, button) in buttons) button.logAsKey("EDIT $action")
    }

    private companion object {
        const val COLUMNS = 5
    }
}
