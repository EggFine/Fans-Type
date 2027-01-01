package com.eggfine.fanstype.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.eggfine.fanstype.R
import com.eggfine.fanstype.keyboard.Board

// What the keyboard makes of the kind of field that the app describes with its inputType and imeOptions.

private fun variation(inputType: Int) = inputType and InputType.TYPE_MASK_VARIATION

/** Fields for numbers and addresses drop or misread Chinese punctuation. */
internal fun takesChinese(inputType: Int) = when (inputType and InputType.TYPE_MASK_CLASS) {
    InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME -> false
    InputType.TYPE_CLASS_TEXT -> when (variation(inputType)) {
        InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> false
        else -> !isPassword(inputType)
    }
    else -> true
}

internal fun isPassword(inputType: Int) = when (inputType and InputType.TYPE_MASK_CLASS) {
    InputType.TYPE_CLASS_TEXT -> variation(inputType) == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
        variation(inputType) == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
        variation(inputType) == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
    InputType.TYPE_CLASS_NUMBER -> variation(inputType) == InputType.TYPE_NUMBER_VARIATION_PASSWORD
    else -> false
}

internal fun isWebAddress(inputType: Int) =
    inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT && variation(inputType) == InputType.TYPE_TEXT_VARIATION_URI

/** Whether whole words are written here at once, when a finger slides over their letters. Not where each letter counts. */
internal fun takesWords(inputType: Int) = inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT &&
    takesChinese(inputType) && !isWebAddress(inputType) && inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS == 0

/** What becomes of a whole word. Shift comes on by itself for one letter at a time, also where the field wants nothing but capitals. */
internal fun capitalsFor(inputType: Int, shift: Capitals) =
    if (shift == Capitals.FIRST && wantsCapitals(inputType) && inputType and InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS != 0) Capitals.ALL else shift

/** Large digits for a field that takes nothing else. Null for the letters. */
internal fun padFor(inputType: Int) = when (inputType and InputType.TYPE_MASK_CLASS) {
    InputType.TYPE_CLASS_NUMBER -> Board.NUMBER
    InputType.TYPE_CLASS_PHONE -> Board.PHONE
    InputType.TYPE_CLASS_DATETIME -> Board.DATE_TIME
    else -> null
}

/** Whether the field wants capitals somewhere, such as at the start of a sentence. The same bits mean something else for numbers. */
internal fun wantsCapitals(inputType: Int) = inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT &&
    inputType and (InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) != 0

/** What Enter does, as [android.inputmethodservice.InputMethodService.sendDefaultEditorAction] decides it. Null for a new line. */
internal fun enterLabel(imeOptions: Int): Int? {
    if (imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return null
    return when (imeOptions and EditorInfo.IME_MASK_ACTION) {
        EditorInfo.IME_ACTION_GO -> R.string.action_go
        EditorInfo.IME_ACTION_SEARCH -> R.string.action_search
        EditorInfo.IME_ACTION_SEND -> R.string.action_send
        EditorInfo.IME_ACTION_NEXT -> R.string.action_next
        EditorInfo.IME_ACTION_DONE -> R.string.action_done
        EditorInfo.IME_ACTION_PREVIOUS -> R.string.action_previous
        else -> null
    }
}
