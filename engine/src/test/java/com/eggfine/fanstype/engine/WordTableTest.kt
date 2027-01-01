package com.eggfine.fanstype.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Test

/** Goes through the table the way librime does. What librime itself makes of it was tried on a computer. */
class WordTableTest {
    private fun tableOf(vararg words: Pair<String, List<Int>>, syllables: Int = 10) =
        Table(wordTable(words.map { (text, code) -> SpelledWord(text, code.toIntArray()) }, syllables))

    private class Table(bytes: ByteArray) {
        private val file = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        private fun target(at: Int) = at + file.getInt(at)
        private val strings = target(60)
        private val vectors = mutableListOf<Int>() // where each list in the trie begins

        init {
            assertEquals(0, strings % 8)
            assertEquals(bytes.size, strings + file.getInt(64))
            assertEquals("We love Marisa.\u0000", String(bytes, strings, 16))
            var at = strings + 16
            fun vector() {
                vectors += at + 8
                at += 8 + (file.getLong(at).toInt() + 7) / 8 * 8
            }
            fun bits() {
                vector()
                at += 8
                repeat(3) { vector() }
            }
            repeat(3) { bits() }
            vector()
            vector()
            at += 16
            vector()
            bits()
            vector()
            assertEquals(bytes.size, at + 8)
        }

        fun textOf(id: Int): String {
            val link = (file.get(vectors[12] + id + 1).toInt() and 0xff) or (file.getInt(vectors[13] + id * 4) shl 8)
            var end = vectors[14] + link
            while (file.get(end).toInt() != 0) end++
            return String(file.array(), vectors[14] + link, end - vectors[14] - link)
        }

        private fun entries(at: Int) = (0 until file.getInt(at)).map { textOf(file.getInt(target(at + 4) + it * 8)) }

        fun find(vararg code: Int): List<String> {
            val index = target(48)
            val head = index + 4 + code[0] * 12
            if (code.size == 1) return entries(head)
            var next = head + 8
            for (depth in 1..2) {
                if (file.getInt(next) == 0) return emptyList()
                val trunk = target(next)
                val node = (0 until file.getInt(trunk)).map { trunk + 4 + it * 16 }.find { file.getInt(it) == code[depth] } ?: return emptyList()
                if (code.size == depth + 1) return entries(node + 4)
                next = node + 12
            }
            if (file.getInt(next) == 0) return emptyList()
            val tail = target(next)
            return (0 until file.getInt(tail)).map { tail + 4 + it * 16 }
                .filter { at -> (0 until file.getInt(at)).map { file.getInt(target(at + 4) + it * 4) } == code.drop(3) }.map { textOf(file.getInt(it + 8)) }
        }
    }

    @Test
    fun `each word is found under its syllables`() {
        val table = tableOf(
            "一二三四" to listOf(1, 2, 3, 4), "二一" to listOf(2, 1), "一二" to listOf(1, 2), "一二三" to listOf(1, 2, 3), "医二" to listOf(1, 2),
            "一二三四五" to listOf(1, 2, 3, 4, 5), "九" to listOf(9), "一三" to listOf(1, 3),
        )
        assertEquals(listOf("一二", "医二"), table.find(1, 2)) // the likely one first
        assertEquals(listOf("一二三"), table.find(1, 2, 3))
        assertEquals(listOf("一二三四"), table.find(1, 2, 3, 4))
        assertEquals(listOf("一二三四五"), table.find(1, 2, 3, 4, 5))
        assertEquals(listOf("二一"), table.find(2, 1))
        assertEquals(listOf("一三"), table.find(1, 3))
        assertEquals(listOf("九"), table.find(9))
        assertEquals(emptyList<String>(), table.find(1))
        assertEquals(emptyList<String>(), table.find(3, 1))
    }

    @Test
    fun `texts are found in a large table as well`() {
        val words = (0 until 3000).map { String(Character.toChars(0x4e00 + it)) + "词".repeat(it % 5 + 1) to listOf(it / 300, it % 300 / 30, it % 30) }
        val table = tableOf(*words.toTypedArray(), syllables = 40)
        for ((text, code) in words) assertEquals(listOf(text), table.find(*code.toIntArray()))
    }
}
