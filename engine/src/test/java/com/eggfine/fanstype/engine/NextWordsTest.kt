package com.eggfine.fanstype.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class NextWordsTest {
    // In the order of their bytes, which is that of the characters
    private val words = NextWords(
        listOf("不错\t的\t了", "今天\t天气\t晚上", "今天天气\t真好", "天\t上", "天气\t预报\t真好", "好\t的").joinToString("\n", postfix = "\n").encodeToByteArray(),
    )

    @Test
    fun findsEveryLine() {
        assertEquals(listOf("的", "了"), words.after("不错"))
        assertEquals(listOf("上"), words.after("天"))
        assertEquals(listOf("的"), words.after("好"))
    }

    @Test
    fun theLongestKnownEndComesFirst() {
        assertEquals(listOf("真好", "预报"), words.after("今天天气"))
        assertEquals(listOf("天气", "晚上", "上"), words.after("我们今天"))
    }

    @Test
    fun nothingForWhatIsNotThere() {
        assertEquals(emptyList<String>(), words.after(""))
        assertEquals(emptyList<String>(), words.after("今天，"))
        assertEquals(emptyList<String>(), words.after("hello"))
        assertEquals(emptyList<String>(), words.after("鑫"))
        assertEquals(emptyList<String>(), NextWords(ByteArray(0)).after("今天"))
    }
}
