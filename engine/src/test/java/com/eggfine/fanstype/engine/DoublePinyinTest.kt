package com.eggfine.fanstype.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DoublePinyinTest {
    private val flypy = DoublePinyin.BUILT_IN.getValue(Spelling.FLYPY)

    @Test
    fun theSchemesOfTheAppAreWholeAndHaveNoConflicts() {
        assertEquals("all but full Pinyin, 9 and 14 keys, one's own, strokes, Wubi, Zhuyin", 7, Spelling.entries.size - DoublePinyin.BUILT_IN.size)
        for ((scheme, keys) in DoublePinyin.BUILT_IN) {
            assertEquals(scheme.name, emptyMap<String, List<String>>(), keys.conflicts)
            assertEquals(scheme.name, DoublePinyin.SOUNDS.toSet(), keys.keys.keys)
            assertEquals(scheme.name, scheme.needsSemicolon, keys.needsSemicolon)
        }
    }

    @Test
    fun aSchemeIsReadAsItWasWritten() {
        for (scheme in DoublePinyin.BUILT_IN.values) assertEquals(scheme, DoublePinyin.parse(scheme.toString()))
        assertNull("nothing", DoublePinyin.parse(""))
        assertNull("without a key for one of them", DoublePinyin.parse(flypy.toString().replace("iang=l", "")))
        assertNull("no key", DoublePinyin.parse(flypy.toString().replace("iang=l", "iang=12")))
        assertNull("punctuation cannot begin a syllable", DoublePinyin.parse(flypy.with("zh", ";").toString()))
        assertTrue("but end it", DoublePinyin.parse(flypy.with("ing", ";").toString())!!.needsSemicolon)
    }

    @Test
    fun twoFinalsOnAKeyAreAConflictOnlyBehindTheSameInitial() {
        assertEquals("never behind the same one", emptyMap<String, List<String>>(), flypy.with("ui", "t").conflicts)
        val scheme = flypy.with("ing", "b") // where in is
        assertEquals(listOf("bin", "bing"), scheme.conflicts["bb"])
        assertEquals(setOf("in", "ing"), scheme.conflictingSounds)
    }

    @Test
    fun anInitialOnTheKeyOfAnotherOneIsAConflict() {
        val scheme = flypy.with("zh", "b")
        assertEquals(listOf("bang", "zhang"), scheme.conflicts["bh"])
        assertEquals("not what follows it", setOf("zh"), scheme.conflictingSounds)
    }

    @Test
    fun syllablesWithoutAnInitialHaveAKeyOfTheirOwn() {
        assertEquals("ang is ah and ai is as it is written", emptyMap<String, List<String>>(), flypy.conflicts)
        assertEquals(listOf("an", "ang"), flypy.with("ang", "n").conflicts["an"])
        val clash = flypy.with(DoublePinyin.ZERO, "u") // where sh is
        assertEquals(listOf("ang", "shang"), clash.conflicts["uh"])
        assertEquals(setOf("sh", DoublePinyin.ZERO), clash.conflictingSounds)
        assertEquals(emptyMap<String, List<String>>(), flypy.with(DoublePinyin.ZERO, "o").conflicts)
    }

    @Test
    fun aKeyShowsItsSoundsInTwoParts() {
        assertEquals(listOf("zh", "ui"), flypy.sounds["v"])
        val scheme = flypy.with("ing", "l").with("uai", "l").with("ü", "y")
        assertEquals(listOf("iang ing", "uai uang"), scheme.sounds["l"])
        assertEquals(listOf("un", "ü"), scheme.sounds["y"])
        assertNull("nothing is left there", scheme.sounds["k"])
    }
}
