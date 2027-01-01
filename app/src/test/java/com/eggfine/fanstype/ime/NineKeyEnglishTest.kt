package com.eggfine.fanstype.ime

import com.eggfine.fanstype.engine.EngineOutput
import com.eggfine.fanstype.engine.Spelling
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NineKeyEnglishTest {
    private val english = NineKeyEnglish(File("src/main/assets/english.txt").readBytes())

    private fun keysFor(word: String) = word.map { letter -> Spelling.NINE.first { letter.uppercaseChar() in it }.first() }.joinToString("")

    /** As many as the engine gives at first, each with so many characters. */
    private fun chinese(length: Int, count: Int = 24) = List(count) { "字".repeat(length - 1) + it.toString(36) }

    private fun among(typed: String, isPinyin: Boolean = true, candidates: List<String> = chinese(1)) =
        english.among(EngineOutput(handled = true, composition = typed, candidates = candidates, nineKeys = keysFor(typed), isPinyin = isPinyin))

    @Test
    fun everyWordIsFoundByItsKeys() {
        val table = "a 200\nAndroid 81\nCD 150\ndon't 160\ninternationalization 70\ninternationalizations 65\nzoo 90\n"
        val few = NineKeyEnglish(table.toByteArray())
        for (word in listOf("Android", "CD", "don't", "internationalization", "internationalizations", "zoo")) {
            val keys = keysFor(word.filter { it != '\'' })
            assertEquals(word, listOf(word), few.among(EngineOutput(handled = true, nineKeys = keys, isPinyin = false)).values.toList())
        }
    }

    @Test
    fun fourteenKeysSpellWordsOfTheirOwn() {
        val words = NineKeyEnglish(File("src/main/assets/english.txt").readBytes(), Spelling.FOURTEEN)
        // hello is G E L L O on them: the names of the keys
        val found = words.among(EngineOutput(handled = true, candidates = chinese(1), nineKeys = "GELLO", isPinyin = false))
        assertEquals("hello", found[1])
        assertEquals("good", words.among(EngineOutput(handled = true, candidates = chinese(1), nineKeys = "GOOD", isPinyin = false)).values.first())
        assertTrue("home" !in words.among(EngineOutput(handled = true, candidates = chinese(1), nineKeys = "GOOD")).values)
    }

    @Test
    fun aWordIsWrittenAsInTheTable() {
        assertTrue("iPhone" in among("iphone").values)
        assertTrue("OK" in among("ok", isPinyin = false).values)
        assertTrue("don't" in among("dont").values)
        assertEquals("not twice with other capitals", 1, among("china").values.count { it.equals("china", ignoreCase = true) })
    }

    @Test
    fun onlyTheWholeWord() {
        assertEquals(emptyMap<Int, String>(), among("keyboar"))
        assertEquals(emptyMap<Int, String>(), among("zzzzzz"))
        assertEquals(emptyMap<Int, String>(), among("internationalizationsandmore"))
        assertEquals(emptyMap<Int, String>(), english.among(EngineOutput(handled = true)))
    }

    @Test
    fun rightBehindTheFirstWhenTheKeysAreNoPinyin() {
        assertEquals("hello", among("hello", isPinyin = false)[1])
        assertEquals("Google", among("google", isPinyin = false)[1])
        assertEquals("there is no Chinese at all", "iPhone", among("iphone", isPinyin = false, candidates = emptyList())[0])
    }

    @Test
    fun atTheEndOfWhatCanBeSeenWhenTheKeysAreAlsoPinyin() {
        assertEquals("behind long ones", "Google", among("google", candidates = chinese(4))[2])
        assertEquals("behind short ones", "good", among("good", candidates = chinese(1))[5])
        assertEquals("four keys may be initials", "boss", among("boss", isPinyin = false, candidates = chinese(2))[3])
        assertEquals("never the first", "Google", among("google", candidates = chinese(20))[1])
    }

    @Test
    fun aRareWordDoesNotGetInTheWay() {
        val found = among("silt")
        assertTrue(found.toString(), "silt" in found.values && found.keys.all { it >= 24 })
        assertEquals("nihao is typed more often than ogham", mapOf(24 to "ogham"), among("nihao", candidates = chinese(2)))
        assertEquals("no Chinese is likely", 1, among("ogham", isPinyin = false).keys.single())
    }

    @Test
    fun oneOrTwoKeysAreChinese() {
        for (typed in listOf("a", "i", "we", "he")) assertEquals(typed, emptyMap<Int, String>(), among(typed))
        assertEquals("nor when it is hardly a word", emptyMap<Int, String>(), among("qc", isPinyin = false))
    }

    @Test
    fun theCommonOnesComeFirstAndOnlyAFew() {
        val found = among("good")
        assertEquals(listOf("good", "home", "gone"), found.values.take(3))
        assertEquals(found.keys.sorted(), found.keys.toList())
        for (typed in listOf("good", "case", "bar", "pap", "mine")) assertTrue(typed, among(typed).size <= 5)
    }
}
