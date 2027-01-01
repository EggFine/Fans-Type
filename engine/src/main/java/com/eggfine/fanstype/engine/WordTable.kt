package com.eggfine.fanstype.engine

import kotlin.math.ln

/** A word and its syllables, by their position in [Readings.syllables]. */
internal class SpelledWord(val text: String, val syllables: IntArray)

/** The weight that most of the words have that rime-ice knows but has not seen often: a common word always comes before them. */
private const val RARE = 100.0

/** librime looks at so many syllables one by one, and at the rest together. */
private const val INDEXED = 3

// The sizes of what is in the file, in bytes
private const val METADATA = 68
private const val HEAD = 12
private const val TRUNK = 16
private const val ENTRY = 8
private const val LONG_ENTRY = 16

/**
 * The words as a table that librime loads beside its dictionary, as if they were in it: what the packs in the schemas name.
 * librime only compiles one from a file in its own format, on a computer, so this writes what Table::Build in
 * dict/table.cc would. Pointers are the distance from where they stand. The version of librime is pinned in fetch.sh;
 * the format has a version of its own, and librime does not load another.
 * @param words the likely ones first
 * @param syllableCount how many syllables the dictionary has
 */
internal fun wordTable(words: List<SpelledWord>, syllableCount: Int): ByteArray {
    val order = words.indices.sortedWith { a, b -> compare(words[a].syllables, words[b].syllables) } // keeps that of equal ones
    val sorted = order.map { words[it].syllables }
    val weights = FloatArray(words.size) { ln(RARE - RARE / 2 * (order[it] + 1) / words.size).toFloat() }
    val image = Image()
    image.allocate(METADATA)
    "Rime::Table/4.0".forEachIndexed { index, character -> image.bytes[index] = character.code.toByte() }
    image.putInt(36, syllableCount)
    image.putInt(40, words.size)
    image.point(44, image.allocate(4)) // the names of the syllables: none, as librime asks the dictionary itself for them

    fun entry(at: Int, index: Int) {
        image.putInt(at, index) // the text, by its position in the strings
        image.putInt(at + 4, weights[index].toRawBits())
    }

    /** Those from [from] until [to] with no more than [depth] syllables. Returns where the longer ones begin. */
    fun entries(at: Int, from: Int, to: Int, depth: Int): Int {
        var end = from
        while (end < to && sorted[end].size == depth) end++
        if (end == from) return end
        image.putInt(at, end - from)
        val list = image.allocate((end - from) * ENTRY)
        image.point(at + 4, list)
        for (index in from until end) entry(list + (index - from) * ENTRY, index)
        return end
    }

    fun longEntries(from: Int, to: Int): Int {
        val tail = image.allocate(4 + (to - from) * LONG_ENTRY)
        image.putInt(tail, to - from)
        for (index in from until to) {
            val at = tail + 4 + (index - from) * LONG_ENTRY
            val rest = sorted[index].size - INDEXED
            val syllables = image.allocate(rest * 4)
            image.putInt(at, rest)
            image.point(at + 4, syllables)
            for (i in 0 until rest) image.putInt(syllables + i * 4, sorted[index][INDEXED + i])
            entry(at + 8, index)
        }
        return tail
    }

    /** Calls back for all from [from] until [to] that have the same syllable at [depth]. */
    fun groups(from: Int, to: Int, depth: Int, onGroup: (syllable: Int, from: Int, to: Int) -> Unit) {
        var start = from
        while (start < to) {
            var end = start + 1
            while (end < to && sorted[end][depth] == sorted[start][depth]) end++
            onGroup(sorted[start][depth], start, end)
            start = end
        }
    }

    fun trunk(from: Int, to: Int, depth: Int): Int {
        var count = 0
        groups(from, to, depth) { _, _, _ -> count++ }
        val trunk = image.allocate(4 + count * TRUNK)
        image.putInt(trunk, count)
        var at = trunk + 4
        groups(from, to, depth) { syllable, start, end ->
            image.putInt(at, syllable)
            val longer = entries(at + 4, start, end, depth + 1)
            if (longer < end) image.point(at + 12, if (depth + 1 < INDEXED) trunk(longer, end, depth + 1) else longEntries(longer, end))
            at += TRUNK
        }
        return trunk
    }

    val index = image.allocate(4 + syllableCount * HEAD)
    image.putInt(index, syllableCount)
    image.point(48, index)
    groups(0, words.size, 0) { syllable, start, end ->
        val at = index + 4 + syllable * HEAD
        val longer = entries(at, start, end, 1)
        if (longer < end) image.point(at + 8, trunk(longer, end, 1))
    }
    val strings = image.allocate(0, alignment = 8)
    image.putStrings(order.map { words[it].text })
    image.point(60, strings)
    image.putInt(64, image.size - strings)
    return image.bytes.copyOf(image.size)
}

/** One that begins with the whole of another comes after it. */
private fun compare(a: IntArray, b: IntArray): Int {
    for (i in 0 until minOf(a.size, b.size)) if (a[i] != b[i]) return a[i] - b[i]
    return a.size - b.size
}

/** A file in memory that grows. Numbers begin with their lowest byte, as on every phone. */
private class Image {
    var bytes = ByteArray(1 shl 16)
        private set
    var size = 0
        private set

    /** Room for so many bytes, all zero. */
    fun allocate(count: Int, alignment: Int = 4): Int {
        val start = (size + alignment - 1) / alignment * alignment
        size = start + count
        if (size > bytes.size) bytes = bytes.copyOf(maxOf(size, bytes.size * 2))
        return start
    }

    fun putInt(at: Int, value: Int) {
        for (i in 0 until 4) bytes[at + i] = (value shr 8 * i).toByte()
    }

    fun point(at: Int, to: Int) = putInt(at, to - at)

    /**
     * The texts as a trie of marisa, the library that librime keeps them in. In this one every text hangs directly from
     * the root, as a whole. Nothing but finding a text by its position works with that, and librime does nothing else.
     * The order is that of LoudsTrie::map_ in louds-trie.cc.
     */
    fun putStrings(texts: List<String>) {
        val all = texts.map { it.encodeToByteArray() }
        val starts = IntArray(all.size)
        for (i in 1 until all.size) starts[i] = starts[i - 1] + all[i - 1].size + 1 // each ends with a zero
        val header = allocate(16)
        "We love Marisa.".forEachIndexed { index, character -> bytes[header + index] = character.code.toByte() }
        putNoBits() // how the nodes hang together
        putBits(all.size, all.size + 2, canFind = true) // at which nodes a text ends
        putBits(all.size, all.size + 1, canFind = false) // which nodes have more than one byte
        val low = vector(all.size + 1)
        for (i in starts.indices) bytes[low + i + 1] = starts[i].toByte()
        val high = vector((all.size + 1) / 2 * 8)
        for (i in starts.indices) putInt(high + i * 4, starts[i] ushr 8)
        putInt(allocate(4), 32) // bits for each of these
        putInt(allocate(4), -1) // all of them set
        putInt(allocate(8), all.size)
        val buffer = vector(all.sumOf { it.size + 1 })
        for (i in all.indices) all[i].copyInto(bytes, buffer + starts[i])
        putNoBits() // where the texts end, if it were not for the zeros
        vector(0) // a cache
        putInt(allocate(4), all.size) // nodes below the root
        putInt(allocate(4), 0) // as usual
    }

    /** Room for a list, behind its size in bytes. What follows is aligned to eight bytes again. */
    private fun vector(size: Int): Int {
        putInt(allocate(8, alignment = 8), size)
        return allocate((size + 7) / 8 * 8)
    }

    private fun putNoBits() {
        vector(0)
        allocate(8)
        repeat(3) { vector(0) }
    }

    /** A zero, [ones] ones, and zeros up to [count], with what helps to count them and, if [canFind], to find one by its number. */
    private fun putBits(ones: Int, count: Int, canFind: Boolean) {
        val bits = vector((count + 63) / 64 * 8)
        for (i in 1..ones) bytes[bits + i / 8] = (bytes[bits + i / 8].toInt() or (1 shl i % 8)).toByte()
        putInt(allocate(4), count)
        putInt(allocate(4), ones)
        fun before(position: Int) = (position - 1).coerceIn(0, ones)
        val blocks = (count + 511) / 512
        val ranks = vector((blocks + 1) * 12)
        for (block in 0..blocks) {
            val start = before(block * 512)
            val at = ranks + block * 12
            putInt(at, start)
            if (block == blocks) break
            val inside = IntArray(8) { before(block * 512 + it * 64) - start }
            putInt(at + 4, inside[1] or (inside[2] shl 7) or (inside[3] shl 15) or (inside[4] shl 23))
            putInt(at + 8, inside[5] or (inside[6] shl 9) or (inside[7] shl 18))
        }
        vector(0) // for finding zeros
        if (!canFind) {
            vector(0)
            return
        }
        val marks = (ones + 511) / 512
        val found = vector((marks + 1) * 4)
        for (mark in 0 until marks) putInt(found + mark * 4, 1 + mark * 512)
        putInt(found + marks * 4, count)
    }
}
