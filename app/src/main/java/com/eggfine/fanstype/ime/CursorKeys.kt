package com.eggfine.fanstype.ime

import android.os.SystemClock
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.inputmethod.InputConnection

/**
 * Moves the cursor with the keys that a hardware keyboard has for it, as only the text field knows where its lines are.
 * @param selects whether the end of the selection moves along, as it does with Shift
 */
class CursorKeys(private val connection: InputConnection, private val selects: Boolean) {
    /** At the start of the text this key would move on to what is above the field. */
    fun up() {
        if (selects || hasSelection() || !connection.getTextBeforeCursor(1, 0).isNullOrEmpty()) press(KeyEvent.KEYCODE_DPAD_UP)
    }

    fun down() {
        if (selects || hasSelection() || !connection.getTextAfterCursor(1, 0).isNullOrEmpty()) press(KeyEvent.KEYCODE_DPAD_DOWN)
    }

    private fun hasSelection() = !connection.getSelectedText(0).isNullOrEmpty()

    fun press(code: Int) {
        val time = SystemClock.uptimeMillis()
        fun send(action: Int, code: Int, meta: Int) = connection.sendKeyEvent(
            KeyEvent(
                time, SystemClock.uptimeMillis(), action, code, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE,
            ),
        )
        // Shift as a key of its own as well: some fields go by that, and others by what the arrow says about it
        val shift = if (selects) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0
        if (selects) send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT, shift)
        send(KeyEvent.ACTION_DOWN, code, shift)
        send(KeyEvent.ACTION_UP, code, shift)
        if (selects) send(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT, 0)
    }
}
