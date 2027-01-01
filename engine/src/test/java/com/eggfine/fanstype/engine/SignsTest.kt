package com.eggfine.fanstype.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SignsTest {
    private val strokes = Spelling.STROKE.signs!!
    private val zhuyin = Spelling.ZHUYIN.signs!!

    @Test
    fun everySignHasTheLetterOfItsSchema() {
        assertEquals("hspnzx", "一丨丿丶乛＊".map { strokes.letterFor("$it") }.joinToString(""))
        assertEquals("nihO", "ㄋㄧㄏㄠ".map { zhuyin.letterFor("$it") }.joinToString(""))
        val schema = File("native/data/fanstype_zhuyin.schema.yaml").readText()
        val (letters, signs) = Regex("xlit/(.+)/(.+)/").find(schema)!!.destructured
        assertEquals(letters, signs.map { zhuyin.letterFor("$it") }.joinToString(""))
        assertTrue("alphabet: " + letters.filter(Char::isLetter) in schema)
    }

    @Test
    fun otherKeysAreNoSigns() {
        for (text in listOf("a", "h", "1", "，", "", "一丨", "ㄋㄧ")) assertNull(text, strokes.letterFor(text) ?: zhuyin.letterFor(text))
        assertNull(Spelling.FULL.signs ?: Spelling.WUBI.signs ?: Spelling.NINE_KEYS.signs)
    }

    @Test
    fun lettersAreShownAsSigns() {
        assertEquals("一丨＊", strokes.show("hsx"))
        assertEquals("ㄋㄧˇ ㄏㄠ", zhuyin.show("ㄋㄧˇ hO"))
        assertEquals("你ㄏㄠˇ", zhuyin.show("你hO3"))
        assertEquals("the point of a number", "3.", zhuyin.show("3."))
    }

    @Test
    fun tonesAreKnown() {
        for (tone in "ˊˇˋ˙") assertTrue(zhuyin.isTone(tone))
        for (other in "ㄋ 你3") assertFalse(zhuyin.isTone(other))
    }

    @Test
    fun onlyTheSoundsOfPinyinCanBeFuzzy() =
        assertEquals(listOf(Spelling.STROKE, Spelling.WUBI), Spelling.entries.filterNot { it.hasPinyin })
}
