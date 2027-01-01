package com.eggfine.fanstype.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class PhraseTest {
    @Test
    fun theFirstOfTheListHasTheMostWeight() {
        val phrases = listOf(Phrase("yx", "me@example.com"), Phrase("yx", "#1 第二句"), Phrase("dz", "👋"))
        assertEquals("# no comment\nme@example.com\tyx\t3\n#1 第二句\tyx\t2\n👋\tdz\t1\n", phraseTable(phrases))
    }

    @Test
    fun aShortcutIsTypedWithTheKeysOfItsLettersOrTheLettersThemselves() {
        assertEquals("# no comment\n我的邮箱\tWW\t1\n我的邮箱\tyx\t1\n", phraseTable(listOf(Phrase("yx", "我的邮箱")), Spelling.NINE_KEYS))
        assertEquals("# no comment\n我的邮箱\tTZ\t1\n我的邮箱\tyx\t1\n", phraseTable(listOf(Phrase("yx", "我的邮箱")), Spelling.FOURTEEN_KEYS))
    }

    @Test
    fun noTextCanAddALineOrAColumn() {
        assertEquals("# no comment\na b c d\tx\t1\n", phraseTable(listOf(Phrase("x", "a\tb\nc\u0000d"))))
    }
}
