package com.eggfine.fanstype.ime

import com.eggfine.fanstype.engine.EngineOutput
import com.eggfine.fanstype.engine.Spelling
import java.util.Arrays

/**
 * The English words that nine or fourteen keys spell, and where they stand among the Chinese for the same keys.
 * @param table as for [English]
 * @property keys the letters on them, one of [Spelling.letterKeys]
 */
class NineKeyEnglish(private val table: ByteArray, val keys: List<String> = Spelling.NINE) {
    private class Word(val text: String, val common: Int)

    /** For each word its first keys and then where its line begins, in the order of the keys. */
    private val index = LongArray(table.count { it == NEW_LINE })
    private val keyOfLetter = IntArray(26) { letter -> keys.indexOfFirst { 'A' + letter in it } }

    init {
        var start = 0
        for (word in index.indices) {
            var end = start
            while (table[end] != SPACE) end++
            index[word] = firstKeys(start, end) shl PLACE_BITS or start.toLong()
            while (table[end] != NEW_LINE) end++
            start = end + 1
        }
        index.sort()
    }

    /**
     * The words to show among the candidates of [output], by their position in the list that the user then sees. Chinese keeps
     * its order and the first place. A common word comes at the end of what can be seen without scrolling, or right behind the
     * first candidate when the keys are no Pinyin. Any other comes behind all of them, for those who look for it.
     */
    fun among(output: EngineOutput): Map<Int, String> {
        val keys = output.nineKeys
        // Two letters are mostly a short syllable or the first ones of a Chinese word
        if (keys.length < 2 || keys.length == 2 && output.isPinyin) return emptyMap()
        val words = wordsFor(keys).filter { it.text !in output.candidates }
        // Up to four keys may also be the first letters of a Chinese word
        val isChineseUnlikely = !output.isPinyin && keys.length > LONGEST_INITIALS
        val (common, others) = words.partition { isChineseUnlikely || it.common >= leastCommon(keys.length) }
        val front = common.take(MOST_IN_FRONT)
        val behind = if (keys.length == 2) emptyList() else (common.drop(MOST_IN_FRONT) + others).take(MOST - front.size)
        val chinese = output.candidates.size
        val place = if (isChineseUnlikely || front.isEmpty()) 1 else lastVisible(output.candidates, front.first().text)
        return front.indices.associate { minOf(place, chinese) + it to front[it].text } +
            behind.indices.associate { chinese + front.size + it to behind[it].text }
    }

    /** The more common ones first. */
    private fun wordsFor(keys: String): List<Word> {
        val wanted = keys.map(::keyOf)
        val first = wanted.take(KEYS_IN_INDEX).foldIndexed(0L) { i, bits, key -> bits or (key.toLong() shl KEY_BITS * (KEYS_IN_INDEX - 1 - i)) }
        val from = Arrays.binarySearch(index, first shl PLACE_BITS).let { if (it < 0) -it - 1 else it }
        return (from until index.size).asSequence().map { index[it] }.takeWhile { it shr PLACE_BITS == first }
            .map { wordAt((it and PLACE).toInt()) }
            .filter { word -> word.text.filter { it != '\'' }.map(::keyOf) == wanted }
            .sortedByDescending { it.common }.distinctBy { it.text.lowercase() }.toList()
    }

    private fun wordAt(start: Int): Word {
        var end = start
        while (table[end] != NEW_LINE) end++
        val line = String(table, start, end - start, Charsets.US_ASCII)
        return Word(line.substringBefore(' '), line.substringAfter(' ').toInt())
    }

    private fun keyOf(letter: Char) = keyOfLetter[letter.uppercaseChar() - 'A']

    /** Those of a word in the [table]. These keys have no apostrophe. */
    private fun firstKeys(start: Int, end: Int): Long {
        var keys = 0L
        var room = KEYS_IN_INDEX
        for (i in start until end) {
            val letter = table[i].toInt().toChar()
            if (letter == '\'' || room == 0) continue
            keys = keys or (keyOf(letter).toLong() shl KEY_BITS * --room)
        }
        return keys
    }

    private companion object {
        const val NEW_LINE = '\n'.code.toByte()
        const val SPACE = ' '.code.toByte()
        const val KEY_BITS = 4
        const val KEYS_IN_INDEX = 10
        const val PLACE_BITS = 21
        const val PLACE = (1L shl PLACE_BITS) - 1

        const val MOST_IN_FRONT = 3
        const val MOST = 5
        const val LONGEST_INITIALS = 4

        /** The room on a phone of 360 dp, around a candidate, and for a letter, in Chinese characters of the usual size. */
        const val VISIBLE = 15.5f
        const val AROUND = 1.2f
        const val LETTER = 0.55f

        /** How common a word has to be, on the scale of [English]: the fewer keys, the more often they are meant as Chinese. */
        fun leastCommon(keys: Int) = when (keys) {
            2 -> 150
            3 -> 140
            4 -> 110
            5 -> 100
            else -> 80
        }

        /** The last position where all of [word] can be seen, but not the first. */
        fun lastVisible(candidates: List<String>, word: String): Int {
            var room = VISIBLE - AROUND - LETTER * word.length
            val fitting = candidates.takeWhile { candidate ->
                room -= AROUND + if (candidate.first().isSurrogate()) 1 else candidate.length // an emoji may have many
                room >= 0
            }
            return fitting.size.coerceAtLeast(1)
        }
    }
}
