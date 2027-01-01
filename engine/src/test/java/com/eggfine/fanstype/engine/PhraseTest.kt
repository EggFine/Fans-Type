package com.eggfine.fanstype.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    private fun shortcutsOf(letters: String, spelling: Spelling) =
        phraseTable(listOf(Phrase(letters, "我的邮箱")), spelling).lines().drop(1).filter { it.isNotEmpty() }.map { it.split('\t')[1] }

    /** As the keys have them. */
    private fun signsOf(letters: String) = shortcutsOf(letters, Spelling.ZHUYIN).map(Signs.ZHUYIN::show)

    @Test
    fun inZhuyinAShortcutIsTypedWithTheSignsOfItsLetters() {
        assertEquals(listOf("ㄧㄒ"), signsOf("yx"))
        assertEquals(listOf("ㄨㄉㄉㄓ", "ㄨㄉㄉㄗ").sorted(), signsOf("wddz").sorted())
        assertEquals(listOf("ㄕㄐ", "ㄙㄐ").sorted(), signsOf("sj").sorted())
        assertEquals(listOf("ㄓ", "ㄓㄏ", "ㄗㄏ").sorted(), signsOf("zh").sorted())
        assertEquals("every letter has a sign", emptyList<Char>(), ('a'..'z').filter { letter -> signsOf("$letter").any { sign -> sign.any { it in 'a'..'z' } } })
        assertTrue("but not without an end", signsOf("zhchshzhchsh").let { all -> all.size in 2..32 && all.all { it.length in 6..12 } })
    }

    @Test
    fun strokesHaveTheirOwnLetters() {
        assertEquals(listOf("hspnz"), shortcutsOf("hspnz", Spelling.STROKE))
        for (letters in listOf("yx", "hsx", "hsa")) assertEquals(letters, emptyList<String>(), shortcutsOf(letters, Spelling.STROKE))
    }

    @Test
    fun noTextCanAddALineOrAColumn() {
        assertEquals("# no comment\na b c d\tx\t1\n", phraseTable(listOf(Phrase("x", "a\tb\nc\u0000d"))))
    }
}
