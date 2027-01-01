package com.eggfine.fanstype.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.eggfine.fanstype.R
import com.eggfine.fanstype.keyboard.Board
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FieldTest {
    @Test
    fun passwordsNumbersAndAddressesTakeNoChinese() {
        val text = InputType.TYPE_CLASS_TEXT
        assertTrue(takesChinese(text or InputType.TYPE_TEXT_FLAG_MULTI_LINE))
        assertTrue("an address bar also searches", takesChinese(text or InputType.TYPE_TEXT_VARIATION_URI))
        assertTrue(isWebAddress(text or InputType.TYPE_TEXT_VARIATION_URI))
        assertFalse(isWebAddress(text or InputType.TYPE_TEXT_VARIATION_NORMAL))
        assertFalse("the same bits mean something else there", isWebAddress(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_TEXT_VARIATION_URI))
        assertFalse(takesChinese(text or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertFalse(takesChinese(text or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD))
        assertFalse(takesChinese(text or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
        assertFalse(takesChinese(text or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS))
        assertFalse(takesChinese(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD))
        assertFalse(takesChinese(InputType.TYPE_CLASS_PHONE))
    }

    @Test
    fun wholeWordsAreWrittenOnlyInOrdinaryText() {
        val text = InputType.TYPE_CLASS_TEXT
        assertTrue(takesWords(text or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES))
        assertTrue(takesWords(text or InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE))
        assertFalse(takesWords(text or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS))
        assertFalse(takesWords(text or InputType.TYPE_TEXT_VARIATION_URI))
        assertFalse(takesWords(text or InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS))
        assertFalse(takesWords(text or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertFalse(takesWords(InputType.TYPE_CLASS_NUMBER))
        assertFalse(takesWords(InputType.TYPE_NULL))
    }

    @Test
    fun aFieldForCapitalsGetsWholeWordsInThem() {
        val text = InputType.TYPE_CLASS_TEXT
        assertEquals(Capitals.ALL, capitalsFor(text or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS, Capitals.FIRST))
        assertEquals("the user has turned Shift off", Capitals.NONE, capitalsFor(text or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS, Capitals.NONE))
        assertEquals(Capitals.FIRST, capitalsFor(text or InputType.TYPE_TEXT_FLAG_CAP_WORDS, Capitals.FIRST))
        assertEquals(Capitals.ALL, capitalsFor(text, Capitals.ALL))
    }

    @Test
    fun fieldsForDigitsGetLargeDigits() {
        assertSame(Board.NUMBER, padFor(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL))
        assertSame(Board.PHONE, padFor(InputType.TYPE_CLASS_PHONE))
        assertSame(Board.DATE_TIME, padFor(InputType.TYPE_CLASS_DATETIME))
        assertNull(padFor(InputType.TYPE_CLASS_TEXT))
        assertNull(padFor(InputType.TYPE_NULL))
    }

    @Test
    fun onlyTextAsksForCapitals() {
        assertTrue(wantsCapitals(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES))
        assertFalse(wantsCapitals(InputType.TYPE_CLASS_TEXT))
        assertFalse("the same bit", wantsCapitals(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED))
    }

    @Test
    fun enterSaysWhatItDoes() {
        assertEquals(R.string.action_search, enterLabel(EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_FULLSCREEN))
        assertNull("a new line", enterLabel(EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION))
        assertNull(enterLabel(EditorInfo.IME_ACTION_NONE))
        assertNull(enterLabel(EditorInfo.IME_ACTION_UNSPECIFIED))
    }
}
