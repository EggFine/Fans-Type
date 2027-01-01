package com.eggfine.fanstype.keyboard

import androidx.annotation.DrawableRes
import com.eggfine.fanstype.R

/** What a button for this shows, instead of its name. Null for what has no picture. */
@DrawableRes
internal fun pictureOf(action: KeyAction): Int? = when (action) {
    KeyAction.MORE -> R.drawable.ic_more
    KeyAction.EMOJI -> R.drawable.ic_emoji
    KeyAction.SIGNS -> R.drawable.ic_signs
    KeyAction.CLIPBOARD -> R.drawable.ic_clipboard
    KeyAction.PHRASES -> R.drawable.ic_phrases
    KeyAction.EDITING -> R.drawable.ic_editing
    KeyAction.VOICE -> R.drawable.ic_voice
    KeyAction.HIDE -> R.drawable.ic_hide
    KeyAction.SWITCH_IME -> R.drawable.ic_keyboard
    KeyAction.SETTINGS -> R.drawable.ic_settings
    KeyAction.ONE_HANDED -> R.drawable.ic_one_handed
    KeyAction.FLOATING -> R.drawable.ic_floating
    KeyAction.SPLIT -> R.drawable.ic_split_keys
    KeyAction.SELECT_ALL -> R.drawable.ic_select_all
    KeyAction.COPY -> R.drawable.ic_copy
    KeyAction.CUT -> R.drawable.ic_cut
    KeyAction.PASTE -> R.drawable.ic_paste
    KeyAction.UNDO -> R.drawable.ic_undo
    KeyAction.LEFT -> R.drawable.ic_left
    KeyAction.RIGHT -> R.drawable.ic_right
    else -> null
}
