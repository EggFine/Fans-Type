package com.eggfine.fanstype.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class ClearingTest {
    @Test
    fun whatBackspaceDeletedComesBackAsWell() {
        assertEquals("吗", deletedSince("你好吗", "你好"))
        assertEquals("哈哈", deletedSince("哈哈哈哈", "哈哈"))
        assertEquals("a", deletedSince("a", ""))
        assertEquals("", deletedSince("你好", "你好"))
    }

    /** Only the last ten characters are read, so another two come into view when two are deleted. */
    @Test
    fun aLongTextIsCutAtItsBeginning() {
        val text = "春眠不觉晓处处闻啼鸟夜来风雨声"
        assertEquals("雨声", deletedSince(text.takeLast(10), text.dropLast(2).takeLast(10)))
        assertEquals("the beginning is in view now", "雨声", deletedSince(text.takeLast(14), text.dropLast(2).takeLast(14)))
    }

    @Test
    fun aTextThatHasBecomeAnotherIsLeftAlone() = assertEquals("", deletedSince("你好吗", "再见"))

    @Test
    fun noEmojiIsSplit() {
        assertEquals("好", wholeCharacters("我👍🏽好", 2))
        assertEquals("好", wholeCharacters("我👍🏽好", 4))
        assertEquals("👍🏽好", wholeCharacters("我👍🏽好", 5))
        assertEquals("你好", wholeCharacters("你好", 2))
    }

    @Test
    fun charactersAreCountedAsAReaderSeesThem() {
        assertEquals(0, countCharacters(""))
        assertEquals(3, countCharacters("我👍🏽好"))
    }
}
