package com.eggfine.fanstype.settings

import com.eggfine.fanstype.design.Design
import com.eggfine.fanstype.keyboard.Key
import com.eggfine.fanstype.keyboard.KeyAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyPagesTest {
    private fun rows(vararg rows: String) = rows.map { row -> row.map { Key(KeyAction.TEXT, it.toString()) } }

    private fun show(rows: List<List<Key>>) = rows.joinToString(" ") { row -> row.joinToString("") { it.label } }

    /** Moves the key at [index] and returns the rows with the key that is then at the new position. */
    private fun move(rows: List<List<Key>>, index: Int, step: Int): Pair<String, String> {
        val (row, column) = positionOf(rows, index)!!
        val (moved, at) = rows.moving(row, column, step)
        return show(moved) to moved.flatten()[at].label
    }

    @Test
    fun aKeyIsFoundByItsPositionInAllRows() {
        val rows = rows("ab", "cde")
        assertEquals(0 to 1, positionOf(rows, 1))
        assertEquals(1 to 0, positionOf(rows, 2))
        assertNull(positionOf(rows, 5))
        assertNull(positionOf(rows, -1))
    }

    @Test
    fun aMovedKeyStaysPicked() {
        val rows = rows("ab", "cde")
        assertEquals("ba cde" to "a", move(rows, 0, 1))
        assertEquals("ab ced" to "e", move(rows, 4, -1))
    }

    @Test
    fun atTheEdgeOfARowAKeyGoesToTheNextOne() {
        val rows = rows("ab", "cde")
        assertEquals("a bcde" to "b", move(rows, 1, 1))
        assertEquals("abc de" to "c", move(rows, 2, -1))
        assertEquals("the row it was alone in is gone", "xab" to "x", move(rows("x", "ab"), 0, 1))
        assertEquals("abx" to "x", move(rows("ab", "x"), 2, -1))
    }

    @Test
    fun aFullRowTakesNoMoreKeys() {
        val rows = rows("ab", "c".repeat(Design.MAX_KEYS_IN_ROW))
        assertEquals(show(rows) to "b", move(rows, 1, 1))
    }
}
