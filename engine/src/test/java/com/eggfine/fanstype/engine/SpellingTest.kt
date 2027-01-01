package com.eggfine.fanstype.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpellingTest {
    private val sounds = ("zh ch sh ai ei ao ou an en ang eng ong ia ie iao iu ian in iang ing iong ua uo uai ui uan un uang ue").split(' ')
    private val double = Spelling.entries.filter { it.schema.startsWith("fanstype_") && it.hasPinyin && it.sounds.isNotEmpty() }

    @Test
    fun everySoundHasOneKeyInDoublePinyin() {
        for (scheme in double) {
            val shown = scheme.sounds.values.flatten() - "ü"
            assertEquals(scheme.name, sounds.sorted(), shown.sorted())
        }
    }

    @Test
    fun aKeyHasRoomForItsSounds() {
        for (scheme in double) assertTrue(scheme.name, scheme.sounds.all { (key, sounds) -> key.length == 1 && sounds.size in 1..2 })
    }

    @Test
    fun everyLetterIsOnOneOfTheNineKeys() {
        assertEquals(('A'..'Z').joinToString(""), Spelling.NINE.joinToString(""))
        assertEquals("MGGAM", Spelling.NINE_KEYS.keysFor("nihao"))
        assertEquals("the names that engine/native/data/fanstype_nine.schema.yaml has", "ADGJMPTW", Spelling.NINE.joinToString("") { it.take(1) })
    }

    @Test
    fun everyLetterIsOnOneOfTheFourteenKeys() {
        assertEquals("qwertyuiopasdfghjklzxcvbnm".uppercase(), Spelling.FOURTEEN.joinToString(""))
        assertEquals("BUGAO", Spelling.FOURTEEN_KEYS.keysFor("nihao"))
        assertEquals("as session.cc has them", "ABCDEDGGUJJLMBOOQEATUCQZTZ", Spelling.FOURTEEN_KEYS.keysFor(('a'..'z').joinToString("")))
        assertEquals("nihao", Spelling.CUSTOM.keysFor("nihao"))
    }

    @Test
    fun wholeSyllablesArePinyin() {
        for (shown in listOf("ni hao", "lv cha", "an e")) assertTrue(shown, Spelling.isPinyin(shown))
        for (shown in listOf("geJJM", "GPGMMD", "bo s s", "tianJP")) assertTrue(shown, !Spelling.isPinyin(shown))
    }

    @Test
    fun fullPinyinShowsNothing() = assertTrue(Spelling.FULL.sounds.isEmpty() && !Spelling.FULL.needsSemicolon)
}
