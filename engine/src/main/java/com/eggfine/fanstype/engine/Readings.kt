package com.eggfine.fanstype.engine

import android.content.Context

/** How characters and words are read, for words without Pinyin. Made by engine/native/readings.sh. */
internal class Readings(lines: Sequence<String>) {
    /** All of the dictionary, where librime calls each by its position. */
    val syllables: List<String>
    private val positions: Map<String, Int>
    private val characters = HashMap<Int, Int>()

    /** Those that are not read like their characters. */
    private val words = HashMap<String, IntArray>()

    init {
        val syllables = mutableListOf<String>()
        val rest = lines.iterator()
        for (line in rest) {
            if (line.isEmpty()) break
            line.substringAfter('\t', "").codePoints().forEach { characters[it] = syllables.size }
            syllables += line.substringBefore('\t')
        }
        this.syllables = syllables
        positions = syllables.withIndex().associate { (index, syllable) -> syllable to index }
        for (line in rest) syllablesOf(line.substringAfter('\t', "").split(' '))?.let { words[line.substringBefore('\t')] = it }
    }

    /** Null when the dictionary does not have all of them. Tones do not matter. */
    fun syllablesOf(spelled: List<String>): IntArray? {
        val found = IntArray(spelled.size) { positions[spelled[it]] ?: positions[withoutTone(spelled[it])] ?: return null }
        return found.takeIf { it.isNotEmpty() }
    }

    /** As the longest known words in [text] are read, and the other characters as they mostly are. Null when one is not known. */
    fun read(text: String): IntArray? {
        val read = ArrayList<Int>(text.length)
        var at = 0
        while (at < text.length) {
            val length = (minOf(LONGEST_WORD, text.length - at) downTo 2).find { text.substring(at, at + it) in words }
            if (length != null) {
                words.getValue(text.substring(at, at + length)).forEach { read += it }
                at += length
                continue
            }
            val character = text.codePointAt(at)
            at += Character.charCount(character)
            if (character == DOT) continue
            read += characters[character] ?: positions[Character.toString(character)]?.takeIf { character in 'A'.code..'Z'.code } ?: return null
        }
        return read.toIntArray().takeIf { it.isNotEmpty() }
    }

    companion object {
        private const val LONGEST_WORD = 4

        /** Between the names of a foreigner. It is not read. */
        const val DOT = '·'.code

        fun load(context: Context) = context.assets.open("readings.txt").bufferedReader().useLines(::Readings)
    }
}

private val TONES = mapOf(
    'ā' to 'a', 'á' to 'a', 'ǎ' to 'a', 'à' to 'a', 'ē' to 'e', 'é' to 'e', 'ě' to 'e', 'è' to 'e', 'ī' to 'i', 'í' to 'i', 'ǐ' to 'i', 'ì' to 'i',
    'ō' to 'o', 'ó' to 'o', 'ǒ' to 'o', 'ò' to 'o', 'ū' to 'u', 'ú' to 'u', 'ǔ' to 'u', 'ù' to 'u', 'ü' to 'v', 'ǖ' to 'v', 'ǘ' to 'v', 'ǚ' to 'v',
    'ǜ' to 'v', 'ń' to 'n', 'ň' to 'n', 'ǹ' to 'n',
)

/** As the dictionary spells it: lv and lve for lü and lüe. */
private fun withoutTone(syllable: String): String {
    val letters = syllable.lowercase().trimEnd { it in '0'..'5' }.map { TONES[it] ?: it }.joinToString("").replace("u:", "v")
    return if (letters == "lue" || letters == "nue") letters.replace('u', 'v') else letters
}
