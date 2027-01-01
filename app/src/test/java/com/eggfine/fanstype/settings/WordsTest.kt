package com.eggfine.fanstype.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WordsTest {
    /** Apart everywhere, so that whatever stays whole does so because of [Words]. */
    private val everywhere = { text: String -> (0..text.length).toList() }

    private fun wordsOf(text: String, boundaries: (String) -> List<Int> = everywhere) = Words(text, boundaries).run { indices.map(::get) }

    @Test
    fun numbersAndCodesStayWhole() {
        for (whole in listOf(
            "13800000000", "138 0000 0000", "138-0000-0000", "+86 138 0000 0000", "+8613800000000", "13800000000-1234", "0571-88888888", "400-800-8888",
            "6222 0000 0000 0000 000", "A1B2-33", "3-2-1008", "3#1002", "SF1234567890123", "33010619900101123X", "482913",
            "10:30", "9:00-18:00", "2026-12-31", "2026/12/31", "1,280.50", "50%", "v1.2.3", "192.168.1.1:8080",
        )) assertEquals(listOf("在", whole, "。"), wordsOf("在$whole。"))
    }

    @Test
    fun linksAndAddressesStayWhole() {
        for (whole in listOf(
            "https://example.com/a?b=1&c=%E4#d", "http://t.cn/A6xyz", "www.example.com", "example.com/path", "example.com:8080/x", "weixin://dl/chat",
            "zhang.san+shop@mail.example.com",
        )) {
            assertEquals(listOf("看", whole, "，", "好"), wordsOf("看$whole，好"))
            assertEquals("the end of a sentence is not a part of it", listOf("(", whole, ")", "."), wordsOf("($whole)."))
        }
    }

    @Test
    fun whatOnlyStandsNearbyIsNotJoined() {
        assertEquals(listOf("2024", "2025"), wordsOf("2024 2025"))
        assertEquals(listOf("1", ",", "2", ",", "3"), wordsOf("1,2,3"))
        assertEquals("only what has a digit", listOf("a", "-", "b"), wordsOf("a-b"))
        assertEquals(listOf("12", "月", "31", "日"), wordsOf("12月31日"))
    }

    @Test
    fun otherWordsAreThoseOfTheSplitter() {
        assertEquals(listOf("取件码", "8-2", "已", "到"), wordsOf("取件码8-2已到") { listOf(3, 4, 5, 6, 7, 8) })
        assertEquals("nothing but the ends", listOf("你好"), wordsOf("你好") { emptyList() })
        assertEquals(emptyList<String>(), wordsOf(""))
    }

    @Test
    fun spaceIsNoWordAndLongSignsAreOne() {
        assertEquals(listOf("好", "……", "！！", "哈", "哈"), wordsOf(" 好……\n\u200B！！ 哈哈 "))
    }

    @Test
    fun neighboursKeepWhatIsBetweenThem() {
        val words = Words("Call me\nat 10:30, ok", everywhere) // C a l l m e a t 10:30 , o k
        assertEquals("me\nat 10:30", words.join(setOf(8, 7, 6, 5, 4)))
        assertEquals("nothing is added between others", "C10:30", words.join(setOf(8, 0)))
        assertEquals("Call me\nat 10:30, ok", words.join(words.indices.toSet()))
        assertEquals("", words.join(emptySet()))
    }

    @Test
    fun longTextsDoNotTakeForever() {
        val start = System.nanoTime()
        for (part in listOf("a-", "a.", "a--", "a%22", "1 ", "1,", "a", "1", "a@", "a.b/", "哈", "+1", "http://")) {
            val text = part.repeat(10_000 / part.length)
            val words = Words(text, everywhere)
            assertEquals(part, text.trim(), words.join(words.indices.toSet()))
            hasNumber(text)
            canTakeApart(text)
        }
        // About a tenth of that. A pattern that starts anew at each place takes seconds.
        assertTrue("too slow", System.nanoTime() - start < 2_000_000_000)
    }

    @Test
    fun accentsAndEmojiStayWithTheirDigit() {
        // As Android has the boundaries
        assertEquals(listOf("1\uFE0F\u20E3", "买", "2\uFE0F\u20E3"), wordsOf("1\uFE0F\u20E3买2\uFE0F\u20E3") { listOf(3, 4, 7) })
        assertEquals(listOf("Pokémon3", "好"), wordsOf("Pokémon3好") { listOf(8, 9) })
        assertEquals(listOf("A1e\u0301", "好"), wordsOf("A1e\u0301好") { listOf(4, 5) })
    }

    @Test
    fun aSingleThingIsNotWorthTakingApart() {
        for (one in listOf("你好", "13800000000", " https://example.com/a-long-one ", "a@example.com", "keyboard", "138 0000 0000")) assertFalse(one, canTakeApart(one))
        for (more in listOf("明天下午三点", "验证码 482913", "13800000000 13800000001", "see you")) assertTrue(more, canTakeApart(more))
    }

    @Test
    fun linksAndNumbersAreFound() {
        assertTrue(hasLink("看这里https://example.com。"))
        assertTrue(hasLink("www.example.com"))
        assertFalse(hasLink("report.pdf，发到 a@example.com"))
        for (text in listOf("验证码482913", "电话 138 0000 0000", "取件码A1B2-33")) assertTrue(text, hasNumber(text))
        for (text in listOf("明天10:30，3个人", "https://example.com/12345678", "user12345@example.com", "没有")) assertFalse(text, hasNumber(text))
    }
}
