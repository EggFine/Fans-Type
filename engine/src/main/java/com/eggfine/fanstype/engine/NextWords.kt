package com.eggfine.fanstype.engine

import android.content.Context

/**
 * Which words often follow others. Knows nothing of what the user types: it comes from the dictionary, by engine/native/next_words.sh.
 * @param table lines in the order of their bytes: what comes before, then what may follow, the likely ones first, separated by tabs
 */
class NextWords(private val table: ByteArray) {
    /** What may follow [text], the likely ones first: after the longest end of it that is known, then after shorter ones. */
    fun after(text: String): List<String> {
        val longest = text.takeLastWhile(::isChinese).takeLast(LONGEST)
        return longest.indices.flatMapTo(LinkedHashSet()) { following(longest.substring(it)) }.take(MOST)
    }

    private fun following(before: String): List<String> {
        val key = before.encodeToByteArray() + TAB
        var low = 0
        var high = table.size
        // Between these two, a line always begins at low
        while (low < high) {
            var start = (low + high) / 2
            while (start > low && table[start - 1] != NEW_LINE) start--
            var end = start
            while (end < table.size && table[end] != NEW_LINE) end++
            val order = compare(start, end, key)
            when {
                order == 0 -> return String(table, start + key.size, end - start - key.size).split('\t')
                order < 0 -> low = minOf(end + 1, high)
                else -> high = start
            }
        }
        return emptyList()
    }

    /** How the line there compares with those that begin with [key]. */
    private fun compare(start: Int, end: Int, key: ByteArray): Int {
        for (i in key.indices) {
            if (start + i >= end) return -1
            val difference = (table[start + i].toInt() and 0xff) - (key[i].toInt() and 0xff)
            if (difference != 0) return difference
        }
        return 0
    }

    private fun isChinese(character: Char) = character in '\u4e00'..'\u9fff'

    companion object {
        private const val TAB = '\t'.code.toByte()
        private const val NEW_LINE = '\n'.code.toByte()

        /** No line has more characters before the first tab that would be worth a look. */
        private const val LONGEST = 6
        private const val MOST = 12

        /** Not for the main thread. */
        fun load(context: Context) = NextWords(context.assets.open("next_words.txt").use { it.readBytes() })
    }
}
