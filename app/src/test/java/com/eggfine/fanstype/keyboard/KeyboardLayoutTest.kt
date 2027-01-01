package com.eggfine.fanstype.keyboard

import com.eggfine.fanstype.engine.Spelling
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardLayoutTest {
    private val pads = listOf(KeyboardLayout.Number, KeyboardLayout.Phone, KeyboardLayout.DateTime)
    private val layouts = listOf(KeyboardLayout.Letters, KeyboardLayout.Symbols, KeyboardLayout.NineKeys, KeyboardLayout.FourteenKeys, StrokeKeys, ZhuyinKeys) + pads

    @Test
    fun rowsFitTheWidthWithoutOverlap() {
        for (layout in layouts) {
            for (row in layout.place(1000f, 400f).groupBy { it.top }.values) {
                assertTrue(row.first().left >= -0.01f && row.last().right <= 1000.01f)
                row.zipWithNext { a, b -> assertEquals(a.right, b.left, 0.01f) }
            }
        }
    }

    @Test
    fun theCentreOfEveryKeyHitsThatKey() {
        for (layout in layouts) {
            val keys = layout.place(1000f, 400f)
            for (key in keys) {
                assertEquals(key, keys.keyAt((key.left + key.right) / 2, (key.top + key.bottom) / 2))
            }
        }
    }

    @Test
    fun touchesBesideAShortRowOrOutsideTheKeysGoToTheNearestKey() {
        val keys = KeyboardLayout.Letters.place(1000f, 400f)
        assertEquals("a", keys.keyAt(1f, 150f)?.key?.label)
        assertEquals("l", keys.keyAt(999f, 150f)?.key?.label)
        assertEquals("q", keys.keyAt(1f, -5f)?.key?.label)
        assertEquals(KeyAction.ENTER, keys.keyAt(999f, 450f)?.key?.action)
    }

    @Test
    fun withoutTheKeyForOtherKeyboardsTheOthersStayInPlace() {
        for (layout in layouts) {
            val rows = layout.withoutGlobe().rows
            assertTrue(rows.none { row -> row.any { it.action == KeyAction.SWITCH_IME } })
            for ((old, new) in layout.rows.zip(rows)) {
                assertEquals(old.map { it.weight }.sum(), new.map { it.weight }.sum(), 0.01f)
                assertEquals(old.map { it.action } - KeyAction.SWITCH_IME, new.map { it.action })
            }
        }
        val own = KeyboardLayout(0, listOf(listOf(Key(KeyAction.SWITCH_IME, ""), Key(KeyAction.TEXT, "a"))))
        assertEquals("no key could take its room", own.rows, own.withoutGlobe().rows)
    }

    @Test
    fun everyPageCountsAsUsualUntilItsKeysAreChanged() {
        for (board in Board.entries) {
            val rows = board.usual.rows
            assertTrue("$board", board.isUsual(rows) && board.isUsual(listOf(KeyboardLayout.DIGITS) + rows))
            assertFalse("$board", board.isUsual(rows.drop(1)) || board.isUsual(rows + listOf(KeyboardLayout.DIGITS)))
        }
    }

    @Test
    fun allLettersAreThere() {
        val labels = KeyboardLayout.Letters.place(1000f, 400f)
            .filter { it.key.action == KeyAction.TEXT }.map { it.key.label }
        assertTrue(labels.containsAll(('a'..'z').map { it.toString() }))
    }

    @Test
    fun heldKeysOfferTheirSymbolsOnce() {
        for (key in layouts.flatMap { it.place(1000f, 400f) }.map { it.key }.filter { it.action == KeyAction.TEXT }) {
            for (held in listOf(key.held, key.heldInChinese)) {
                assertTrue("${key.label} offers nothing twice or empty", held.distinct() == held && "" !in held)
                assertTrue("${key.label} offers too many for a narrow screen", held.size <= 7)
            }
        }
    }

    @Test
    fun everyPadHasAllDigitsAndAWayOut() {
        for (pad in pads) {
            val keys = pad.place(1000f, 400f).map { it.key }
            assertTrue(keys.map { it.label }.containsAll(('0'..'9').map { it.toString() }))
            assertTrue(keys.map { it.action }.containsAll(listOf(KeyAction.BACKSPACE, KeyAction.ENTER, KeyAction.SYMBOLS, KeyAction.SWITCH_IME)))
        }
    }

    @Test
    fun theFourteenKeysAreWhereTheLettersAre() {
        val rows = KeyboardLayout.FourteenKeys.rows
        val keys = rows.flatten().filter { it.action == KeyAction.NINE }
        assertEquals(listOf("QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM", ""), rows.map { row -> row.filter { it.action == KeyAction.NINE }.joinToString("") { it.label } })
        assertEquals(Spelling.FOURTEEN, keys.map { it.label })
        assertEquals(listOf("1", "2", "q", "w", "Q", "W"), keys.first().held)
        assertEquals(listOf("）", "l", "L"), keys.first { it.label == "L" }.held)
        assertTrue("nothing twice", keys.all { it.held.distinct() == it.held })
        assertTrue("a full row", rows.all { row -> kotlin.math.abs(row.sumOf { it.weight.toDouble() } - 10) < 0.01 })
    }

    @Test
    fun theNineKeysHaveAllLettersAndTheirDigits() {
        val keys = KeyboardLayout.NineKeys.rows.flatten()
        assertEquals(Spelling.NINE, keys.filter { it.action == KeyAction.NINE }.map { it.label })
        assertEquals("23456789", keys.filter { it.action == KeyAction.NINE }.joinToString("") { it.held.first() })
        assertTrue(keys.filter { it.action == KeyAction.NINE }.all { key -> key.held.containsAll(key.label.lowercase().map { it.toString() }) })
        assertTrue("a full row", KeyboardLayout.NineKeys.rows.all { row -> kotlin.math.abs(row.sumOf { it.weight.toDouble() } - 10) < 0.01 })
    }

    @Test
    fun theStrokesAndZhuyinAreAllThere() {
        fun labels(layout: KeyboardLayout) = layout.rows.flatten().filter { it.action == KeyAction.TEXT }.map { it.label }
        assertTrue(labels(StrokeKeys).containsAll(Spelling.STROKE.sounds.keys))
        val zhuyin = labels(ZhuyinKeys)
        assertTrue(zhuyin.containsAll("ㄅㄆㄇㄈㄉㄊㄋㄌㄍㄎㄏㄐㄑㄒㄓㄔㄕㄖㄗㄘㄙㄧㄨㄩㄚㄛㄜㄝㄞㄟㄠㄡㄢㄣㄤㄥㄦˊˇˋ˙".map { "$it" }))
        assertEquals(zhuyin.distinct(), zhuyin)
        assertTrue("full rows", StrokeKeys.rows.all { row -> kotlin.math.abs(row.sumOf { it.weight.toDouble() } - 10) < 0.01 })
        assertTrue("full rows", ZhuyinKeys.rows.all { row -> kotlin.math.abs(row.sumOf { it.weight.toDouble() } - 11) < 0.01 })
    }

    @Test
    fun aScreenReaderNeverSeesTheSameIdInTwoLayouts() {
        val ids = layouts.flatMap { layout -> layout.place(1000f, 400f).indices.map { layout.firstId + it } }
        assertEquals(ids.distinct(), ids)
    }

    @Test
    fun theFirstRowOffersTheDigits() {
        val firstRow = KeyboardLayout.Letters.place(1000f, 400f).filter { it.top == 0f }
        assertEquals("1234567890", firstRow.joinToString("") { it.key.held.single() })
    }

    @Test
    fun theSymbolsLeadToAllOthersAndMissNoneOfAscii() {
        val keys = KeyboardLayout.Symbols.rows.flatten()
        assertEquals(1, keys.count { it.action == KeyAction.SIGNS })
        for (held in listOf(keys.flatMap { it.held }, keys.flatMap { it.heldInChinese })) {
            val offered = keys.map { it.label } + held
            assertEquals(emptyList<Char>(), ('!'..'~').filter { !it.isLetter() && it.toString() !in offered })
        }
    }

    @Test
    fun aRowWithTooManyKeysStillFits() {
        val rows = listOf(KeyboardLayout.DIGITS + KeyboardLayout.DIGITS, KeyboardLayout.DIGITS)
        val keys = KeyboardLayout(0, rows).place(1000f, 400f).groupBy { it.top }.values.toList()
        assertEquals(1000f, keys[0].last().right, 0.01f)
        assertEquals("the other rows keep their size", 100f, keys[1].first().let { it.right - it.left }, 0.01f)
    }

    @Test
    fun theSemicolonOfDoublePinyinFollowsTheLOnce() {
        val rows = KeyboardLayout.Letters.withSemicolon().rows
        assertEquals("asdfghjkl;", rows[1].joinToString("") { it.label })
        assertEquals(KeyboardLayout.Letters.rows - listOf(KeyboardLayout.Letters.rows[1]), rows - listOf(rows[1]))
        val own = KeyboardLayout(0, KeyboardLayout.Letters.rows + listOf(rows[1].takeLast(1)))
        assertEquals("the user has one already", own, own.withSemicolon())
        val withoutL = KeyboardLayout(0, listOf(KeyboardLayout.DIGITS))
        assertEquals("1234567890;", withoutL.withSemicolon().rows.single().joinToString("") { it.label })
    }
}
