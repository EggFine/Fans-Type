package com.eggfine.fanstype.ime

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EnglishTest {
    private val english = English(File("src/main/assets/english.txt").readBytes())

    @Test
    fun theWordsAreInOrder() {
        val words = File("src/main/assets/english.txt").readLines().map { it.substringBefore(' ').lowercase() }
        assertEquals(words.sorted(), words)
    }

    @Test
    fun completes() {
        assertEquals("keyboard", english.completions("keyb").first())
        assertEquals("tomorrow", english.completions("tomo").first())
        assertTrue("iPhone" in english.completions("iph"))
        assertTrue("China" in english.completions("china"))
        assertTrue(english.completions("th").containsAll(listOf("the", "this", "that")))
        assertEquals("Hello", english.completions("Hell").first { it.startsWith("Hello") })
        assertEquals("KEYBOARD", english.completions("KEYB").first())
        assertTrue("iPhone" in english.completions("Iph"))
        assertTrue("I'm" in english.completions("I'"))
    }

    @Test
    fun corrects() {
        for ((typed, meant) in listOf("teh" to "the", "hte" to "the", "recieve" to "receive", "dont" to "don't", "tomorow" to "tomorrow", "definitly" to "definitely", "becuase" to "because")) {
            assertEquals(typed, meant, english.completions(typed).first())
        }
    }

    @Test
    fun nothingToAdd() {
        assertEquals(emptyList<String>(), english.completions(""))
        assertEquals(emptyList<String>(), english.completions("t"))
        assertEquals(emptyList<String>(), english.completions("zzzzzz"))
        assertEquals(emptyList<String>(), english.completions("''"))
        assertTrue("the" !in english.completions("the"))
    }
}
