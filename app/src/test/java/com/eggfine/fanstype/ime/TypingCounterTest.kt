package com.eggfine.fanstype.ime

import com.eggfine.fanstype.settings.Typed
import org.junit.Assert.assertEquals
import org.junit.Test

class TypingCounterTest {
    private var day = 100L
    private var now = 0L
    private val counter = TypingCounter { day }

    /** Each text with one key, [gap] milliseconds after the one before. */
    private fun type(vararg texts: String, gap: Long = 0) = texts.forEach { counter.type(it, now.also { now += gap }) }

    private fun counted() = counter.take().values.fold(Typed(), Typed::plus)

    @Test
    fun `Chinese is counted by characters and English by words`() {
        type("你好", "，", "h", "e", "y", " ", "don't", ".", "世界2024年", "😀")
        assertEquals(Typed(characters = 5, words = 2), counted())
        type("我用Android手机")
        assertEquals(Typed(characters = 4, words = 1), counted())
        assertEquals("taken only once", Typed(), counted())
    }

    @Test
    fun `a word goes on after Backspace and when it is completed`() {
        type("h", "e", "k", "", "l", "hello ")
        assertEquals(Typed(words = 1), counted())
        type("a")
        counter.endWord()
        type("b")
        assertEquals("another field", Typed(words = 2), counted())
    }

    @Test
    fun `pauses are no typing`() {
        type("", "", "你好", gap = 1000)
        now += 60_000
        type("世", "界", gap = 2000)
        assertEquals(Typed(characters = 4, millis = 4000), counted())
    }

    @Test
    fun `a clock that goes back costs no time`() {
        now = 90_000
        type("一")
        now = 10
        type("二")
        assertEquals(Typed(characters = 2), counted())
    }

    @Test
    fun `what was not typed leaves no trace`() {
        type("你", gap = 1000)
        counter.isPaused = true
        type("粘贴的一段文字 and more", gap = 1000)
        counter.isPaused = false
        type("好")
        assertEquals(Typed(characters = 2, millis = 2000), counted())
    }

    @Test
    fun `each day has its own, also when the date goes back`() {
        type("一", gap = 1000)
        day = 101 // midnight
        type("二三", gap = 1000)
        day = 99 // another time zone, or a clock that was set
        type("四")
        assertEquals(mapOf(100L to Typed(1), 101L to Typed(2, millis = 1000), 99L to Typed(1, millis = 1000)), counter.take())
    }
}
