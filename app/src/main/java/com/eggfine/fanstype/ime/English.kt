package com.eggfine.fanstype.ime

import android.content.Context

/**
 * What an English word that is being typed may become.
 * @param table lines with a word and how common it is, in the order of the words in lower case, by tools/english-words.py
 */
class English(private val table: ByteArray) {
    private class Word(val text: String, val common: Int)

    /** Longer words that begin with [typed], and for one that is no word what may have been meant. Written with the capitals of [typed]. */
    fun completions(typed: String): List<String> {
        if (typed.length < 2) return emptyList()
        val key = typed.lowercase()
        val longer = beginningWith(key).toMutableList()
        val isWord = longer.any { it.text.equals(typed, ignoreCase = true) }
        // A mistake is less likely than a word that is not complete yet
        if (!isWord && typed.length > 2 && longer.none { it.common >= COMMON }) {
            longer += changesOf(key).flatMap(::wordsLike).map { Word(it.text, it.common - LESS_LIKELY) }
        }
        return longer.sortedByDescending { it.common }.map { it.text.withCapitalsOf(typed) }.filter { it != typed }.distinct().take(MOST)
    }

    private fun beginningWith(key: String) = words(firstLine(key)).takeWhile { it.text.startsWith(key, ignoreCase = true) }.toList()

    private fun wordsLike(key: String) = words(firstLine(key)).takeWhile { it.text.equals(key, ignoreCase = true) }.toList()

    /** With two letters exchanged, or one that is missing, wrong or too much. The first letter is hardly ever wrong. */
    private fun changesOf(key: String): Set<String> {
        val changes = LinkedHashSet<String>()
        for (i in 1..key.length) {
            val before = key.take(i)
            if (i < key.length) {
                changes += before + key.drop(i + 1)
                for (letter in LETTERS) changes += before + letter + key.drop(i + 1)
            }
            for (letter in LETTERS) changes += before + letter + key.drop(i)
            if (i < key.length) changes += key.take(i - 1) + key[i] + key[i - 1] + key.drop(i + 1)
        }
        return changes - key
    }

    private fun words(from: Int) = sequence {
        var start = from
        while (start < table.size) {
            var end = start
            while (end < table.size && table[end] != NEW_LINE) end++
            val line = String(table, start, end - start, Charsets.US_ASCII)
            yield(Word(line.substringBefore(' '), line.substringAfter(' ').toInt()))
            start = end + 1
        }
    }

    /** Where the first word is that does not come before [key]. */
    private fun firstLine(key: String): Int {
        var low = 0
        var high = table.size
        while (low < high) {
            var start = (low + high) / 2
            while (start > low && table[start - 1] != NEW_LINE) start--
            var end = start
            while (end < table.size && table[end] != NEW_LINE) end++
            if (isBefore(start, key)) low = minOf(end + 1, high) else high = start
        }
        return low
    }

    private fun isBefore(start: Int, key: String): Boolean {
        for ((i, wanted) in key.withIndex()) {
            val letter = table[start + i].toInt().toChar().lowercaseChar()
            // A space ends the word, and comes before everything that is in one
            if (letter != wanted) return letter < wanted
        }
        return false
    }

    private fun String.withCapitalsOf(typed: String) = when {
        typed.count { it.isLetter() } > 1 && typed.none { it.isLowerCase() } -> uppercase()
        typed.first().isUpperCase() && none { it.isUpperCase() } -> replaceFirstChar { it.uppercase() } // iPhone stays as it is
        else -> this
    }

    /** The same words for [Spelling.letterKeys]. Not for the main thread. */
    fun onKeys(keys: List<String>) = NineKeyEnglish(table, keys)

    /** The same words for a finger that slides over their letters. Not for the main thread. */
    fun forGlide() = Glide(table)

    companion object {
        private const val NEW_LINE = '\n'.code.toByte()
        private const val LETTERS = "abcdefghijklmnopqrstuvwxyz'"
        private const val MOST = 12

        // Of 255, on a scale where 10 more means twice as often
        private const val COMMON = 100
        private const val LESS_LIKELY = 20

        /** Not for the main thread. */
        fun load(context: Context) = English(context.assets.open("english.txt").use { it.readBytes() })
    }
}
