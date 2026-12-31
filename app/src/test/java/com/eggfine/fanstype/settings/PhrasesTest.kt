package com.eggfine.fanstype.settings

import com.eggfine.fanstype.design.Design
import com.eggfine.fanstype.engine.Phrase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhrasesTest {
    @Test
    fun phrasesComeBackAsTheyWereStored() {
        val phrases = listOf(Phrase("yx", "me@example.com"), Phrase("yx", " \"第二句\"\\ 👋"), Phrase("dz", "#1"))
        assertEquals(phrases, phrasesOf(phrases.toJson()))
        assertEquals(emptyList<Phrase>(), phrasesOf(emptyList<Phrase>().toJson()))
        assertEquals("nothing stored yet", emptyList<Phrase>(), phrasesOf(null))
    }

    @Test
    fun whatIsNoPhraseIsLeftOut() {
        assertEquals(emptyList<Phrase>(), phrasesOf("{"))
        assertEquals(listOf(Phrase("b", "好")), phrasesOf("""[3,null,{"text":"a"},{"shortcut":"1","text":"a"},{"shortcut":"b","text":"好"}]"""))
    }

    @Test
    fun aShortcutConsistsOfLettersOnly() {
        assertEquals("yx", phraseOf("Y x", "a")?.shortcut)
        for (wrong in listOf("", " ", "y1", "邮箱", "é", "a".repeat(13))) assertNull(wrong, phraseOf(wrong, "a"))
        assertEquals(12, phraseOf("a".repeat(12), "a")?.shortcut?.length)
    }

    @Test
    fun aPhraseHasTextButNotTooMuch() {
        assertNull(phraseOf("a", "  "))
        assertEquals(Design.MAX_TEXT, phraseOf("a", "字".repeat(Design.MAX_TEXT))?.text?.length)
        assertNull("never stored without its end", phraseOf("a", "字".repeat(Design.MAX_TEXT + 1)))
    }
}
