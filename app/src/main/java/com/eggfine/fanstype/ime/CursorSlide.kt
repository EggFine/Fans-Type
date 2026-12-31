package com.eggfine.fanstype.ime

import android.view.inputmethod.InputConnection
import java.text.BreakIterator
import kotlin.math.abs

/**
 * Moves the cursor while a finger slides along the space bar, starting from the selection [start] to [end]. Keeps count
 * itself, because the app reports the new place only later. Arrow keys would do without counting, but at the end of the
 * text they move on to the next field.
 */
class CursorSlide(private val connection: InputConnection, private var start: Int, private var end: Int) {
    /** @param steps how many characters to go, to the left when negative */
    fun move(steps: Int) {
        val reach = abs(steps) * LONGEST_CHARACTER
        val text = (if (steps < 0) connection.getTextBeforeCursor(reach, 0) else connection.getTextAfterCursor(reach, 0)) ?: return
        val to = (if (steps < 0) start else end) + lengthOfSteps(text, steps)
        if (to == start && to == end) return
        connection.setSelection(to, to)
        start = to
        end = to
    }

    private companion object {
        /** An emoji can consist of a dozen parts. */
        const val LONGEST_CHARACTER = 16
    }
}

/** How far to go in [text], which ends at the cursor when [steps] is negative and begins there otherwise. Never splits an emoji. */
internal fun lengthOfSteps(text: CharSequence, steps: Int): Int {
    val characters = BreakIterator.getCharacterInstance()
    characters.setText(text.toString())
    if (steps < 0) characters.last()
    repeat(abs(steps)) { if (steps < 0) characters.previous() else characters.next() }
    // At the end of the text the iterator stays where it is
    return if (steps < 0) characters.current() - text.length else characters.current()
}
