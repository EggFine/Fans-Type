package com.eggfine.fanstype.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitRowsTest {
    private val width = 800f
    private val key = splitKeyWidth(width)

    private fun names(keys: List<Key>) = keys.joinToString(" ") { if (it.action == KeyAction.TEXT || it.action == KeyAction.NINE) it.label else it.action.name }
    private fun split(vararg labels: String) = splitRow(labels.map { if (it == "_") Key(KeyAction.SPACE, "", 3f) else Key(KeyAction.TEXT, it) })
        .let { (left, right) -> names(left) + " | " + names(right) }

    private fun halves(layout: KeyboardLayout) = layout.rows.map { row -> splitRow(row).let { (left, right) -> names(left) + " | " + names(right) } }

    @Test
    fun lettersAreCutWhereTheHandsMeet() {
        assertEquals(
            listOf(
                "q w e r t | y u i o p", "a s d f g | h j k l", "SHIFT z x c v | b n m BACKSPACE",
                "SYMBOLS SWITCH_IME SWITCH_LANGUAGE , SPACE | SPACE . ENTER",
            ),
            halves(KeyboardLayout.Letters),
        )
    }

    @Test
    fun nineKeysAndDigitsKeepTheirColumns() {
        assertEquals(
            listOf("READING SEPARATOR ABC | DEF BACKSPACE", "READING GHI JKL | MNO CLEAR", "READING PQRS TUV | WXYZ DIGITS", "SYMBOLS SWITCH_IME SWITCH_LANGUAGE SPACE | SPACE ENTER"),
            halves(KeyboardLayout.NineKeys),
        )
        assertEquals(listOf("1 2 3 | BACKSPACE", "4 5 6 | -", "7 8 9 | ,", "SYMBOLS SWITCH_IME 0 | . ENTER"), halves(KeyboardLayout.Number))
        val keys = KeyboardLayout.Number.place(width, 400f, key).associateBy { it.key.label }
        assertEquals(keys.getValue("8").left, keys.getValue("0").left, 0.5f)
        assertEquals("1 2 3 4 5 | 6 7 8 9 0", splitRow(KeyboardLayout.DIGITS).let { (left, right) -> names(left) + " | " + names(right) })
    }

    @Test
    fun rowsOfTheUsersOwnHaveSpaceOnBothSidesToo() {
        assertEquals("SPACE | SPACE", split("_"))
        assertEquals("SPACE | SPACE a b c", split("_", "a", "b", "c"))
        assertEquals("a b c d e f g SPACE | h i j SPACE", split("a", "b", "c", "d", "e", "f", "g", "h", "i", "j", "_"))
        assertEquals("a | ", split("a"))
        assertEquals("a | b", split("a", "b"))
    }

    @Test
    fun halvesAreAtTheEdgesAndNeverMeet() {
        for (width in listOf(600f, 640f, 800f, 1280f)) for (board in Board.entries) for (layout in listOf(board.usual, board.usual.withoutGlobe(), KeyboardLayout(0, board.usual.rows + listOf(KeyboardLayout.DIGITS + KeyboardLayout.DIGITS)))) {
            val unit = splitKeyWidth(width)
            val keys = layout.place(width, 400f, unit)
            for ((index, row) in keys.groupBy { it.top }.values.withIndex()) {
                val (left, right) = splitRow(layout.rows[index])
                assertEquals(left.size + right.size, row.size)
                val name = "$board $width row $index"
                assertTrue(name, row.first().left in 0f..unit && row.last().right in width - unit..width + 0.01f)
                row.zipWithNext { a, b -> assertTrue(name, b.left - a.right > -0.01f) }
                assertTrue(name, row[left.size].left - row[left.size - 1].right >= unit)
            }
        }
    }

    @Test
    fun aTouchInTheGapCountsOnlyCloseToAKey() {
        val keys = KeyboardLayout.Letters.place(width, 400f, key)
        val t = keys.first { it.key.label == "t" }
        fun at(x: Float) = keys.keyAt(x, 50f, key * SPLIT_REACH)?.key?.label
        assertEquals("t", at(t.right + key / 2))
        assertNull(at(width / 2))
        assertEquals("y", at(keys.first { it.key.label == "y" }.left - key / 2))
        assertEquals("a", keys.keyAt(0f, 150f, key * SPLIT_REACH)?.key?.label)
        assertEquals("l", keys.keyAt(width, 150f, key * SPLIT_REACH)?.key?.label)
    }

    @Test
    fun aFloatingKeyboardIsAlwaysFullyOnTheScreen() {
        for (share in listOf(-1f, 0f, 0.3f, 1f, 7f)) for (to in listOf(300, 900, 2000)) {
            val start = startOf(share, 20, to, 250)
            assertTrue("$share $to", start >= 20 && start + 250 <= to)
            assertEquals(share.coerceIn(0f, 1f), shareOf(start.toFloat(), 20, to, 250), 0.02f)
        }
        assertEquals("at the same edge on another screen", 2000 - 250, startOf(shareOf(650f, 0, 900, 250), 0, 2000, 250))
        assertEquals("no room to move", 20, startOf(1f, 20, 200, 250))
    }

    @Test
    fun aFloatingKeyboardIsSmallerThanTheScreen() {
        assertEquals("80 percent of a phone", 0.8f, floatScale(1080, 700, 1080, 2000, 945, isUpright = true), 0.01f)
        assertEquals("never wider than a phone", 360f, 411 * floatScale(411, 300, 1200, 700, 360, isUpright = false), 0.1f)
        assertTrue("a low screen", 300 * floatScale(411, 300, 800, 200, 360, isUpright = false) <= 200.01f)
    }

    @Test
    fun aFloatingKeyboardIsAsWideAsTheUserWants() {
        fun shown(chosen: Float, roomWidth: Int = 400, roomHeight: Int = 800) =
            411 * floatScale(411, 300, roomWidth, roomHeight, 360, isUpright = true, chosen, narrowest = 240f)
        assertEquals(300f, shown(300f), 0.1f)
        assertEquals("the keys stay large enough", 240f, shown(20f), 0.1f)
        assertEquals("the whole width", 400f, shown(900f), 0.1f)
        assertEquals("a tablet", 411 * 1.4f, shown(900f, roomWidth = 1200), 0.1f)
        assertEquals("a low screen", 411 * 2 / 3f, shown(390f, roomHeight = 200), 0.1f)
        assertEquals("never outside a narrow window", 200f, shown(300f, roomWidth = 200), 0.1f)
    }
}
