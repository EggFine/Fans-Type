package com.eggfine.fanstype.ime

import kotlin.math.abs
import kotlin.math.sqrt

/** The way of a finger over the keys, in pixels. Takes its room once, as nothing may be allocated while the finger moves. */
class GlidePath {
    val x = FloatArray(MOST)
    val y = FloatArray(MOST)
    var size = 0
        private set

    fun clear() {
        size = 0
    }

    fun add(x: Float, y: Float) {
        if (size == MOST) thin()
        this.x[size] = x
        this.y[size++] = y
    }

    /** Every second point is enough for a finger that has been on its way for so long. */
    private fun thin() {
        size = MOST / 2
        for (i in 0 until size) {
            x[i] = x[2 * i]
            y[i] = y[2 * i]
        }
    }

    private companion object {
        /** About three seconds. */
        const val MOST = 720
    }
}

/**
 * Where the middle of each letter from a to z is, in pixels, and the size of a key. Distances count in keys, across and down
 * each in its own measure, so it does not matter how the user has sized and arranged them.
 */
class LetterPlaces(val x: FloatArray, val y: FloatArray, val keyWidth: Float, val keyHeight: Float)

/** What Shift makes of a word. */
enum class Capitals { NONE, FIRST, ALL }

/** A word with a capital of its own, such as iPhone, gets no other at its start. */
internal fun String.with(capitals: Capitals) = when (capitals) {
    Capitals.NONE -> this
    Capitals.FIRST -> if (any { it.isUpperCase() }) this else replaceFirstChar { it.uppercase() }
    Capitals.ALL -> uppercase()
}

/**
 * Finds the English words that a finger may have meant that has slid over their letters, in the way of SHARK2: the path is
 * compared with the one that leads straight from letter to letter of each word, by place and by shape, and of two words
 * that are as close the more common one wins. Double letters and apostrophes leave no trace in a path.
 * Not for more than one thread at a time.
 * @param table see [English]
 */
class Glide(private val table: ByteArray) {
    /** Where the words begin in the [table], sorted by their first and last letters, and where each of these pairs begins. */
    private val words: IntArray
    private val pairs = IntArray(LETTERS * LETTERS + 1)

    // The path and that of a word, each as points at equal distances, in keys
    private val pathX = FloatArray(POINTS)
    private val pathY = FloatArray(POINTS)
    private val wordX = FloatArray(POINTS)
    private val wordY = FloatArray(POINTS)

    /** How far each letter is from each point of the path, squared, and how far the letters are from each other. */
    private val toPath = FloatArray(LETTERS * POINTS)
    private val between = FloatArray(LETTERS * LETTERS)
    private val letterX = FloatArray(LETTERS)
    private val letterY = FloatArray(LETTERS)

    /** The word that is being compared: its letters without repetitions. */
    private val letters = IntArray(LONGEST)
    private val costs = FloatArray(POINTS + 1)

    private val best = IntArray(MOST)
    private val bestScores = FloatArray(MOST)
    private var found = 0

    init {
        var count = 0
        forEachWord { _, pair ->
            pairs[pair + 1]++
            count++
        }
        for (pair in 1..LETTERS * LETTERS) pairs[pair] += pairs[pair - 1]
        words = IntArray(count)
        val next = pairs.copyOf()
        forEachWord { start, pair -> words[next[pair]++] = start }
    }

    /** Those with at least two different letters, as the finger has to go somewhere. */
    private inline fun forEachWord(action: (Int, Int) -> Unit) {
        var start = 0
        while (start < table.size) {
            val count = readLetters(start)
            if (count > 1) action(start, letters[0] * LETTERS + letters[count - 1])
            while (start < table.size && table[start] != NEW_LINE) start++
            start++
        }
    }

    /** Returns how many [letters] the word at this place has. */
    private fun readLetters(start: Int): Int {
        var count = 0
        var at = start
        while (table[at] != SPACE) {
            val letter = (table[at++].toInt() or 0x20) - 'a'.code
            if (letter !in 0 until LETTERS || count > 0 && letters[count - 1] == letter) continue
            if (count == LONGEST) return 0
            letters[count++] = letter
        }
        return count
    }

    /** The likeliest word first, and others that are not much less likely. Nothing when the path is like none of them. */
    fun words(path: GlidePath, places: LetterPlaces): List<String> {
        found = 0
        if (path.size < 2) return emptyList()
        val length = measure(path, places)
        for (first in 0 until LETTERS) {
            if (toPath[first * POINTS] > FARTHEST_END * FARTHEST_END) continue
            for (last in 0 until LETTERS) {
                if (toPath[last * POINTS + POINTS - 1] > FARTHEST_END * FARTHEST_END) continue
                for (i in pairs[first * LETTERS + last] until pairs[first * LETTERS + last + 1]) compare(words[i], length)
            }
        }
        val least = bestScores[0] - LESS_LIKELY
        return (0 until found).filter { bestScores[it] >= least }.map { textAt(best[it]) }
    }

    /** Fills everything that depends only on the path and the keys. Returns the length of the path. */
    private fun measure(path: GlidePath, places: LetterPlaces): Float {
        for (letter in 0 until LETTERS) {
            letterX[letter] = places.x[letter] / places.keyWidth
            letterY[letter] = places.y[letter] / places.keyHeight
        }
        var length = 0f
        for (i in 1 until path.size) length += distance((path.x[i] - path.x[i - 1]) / places.keyWidth, (path.y[i] - path.y[i - 1]) / places.keyHeight)
        val step = length / (POINTS - 1)
        var point = 0
        var gone = 0f
        for (i in 1 until path.size) {
            val x = path.x[i - 1] / places.keyWidth
            val y = path.y[i - 1] / places.keyHeight
            val right = path.x[i] / places.keyWidth - x
            val down = path.y[i] / places.keyHeight - y
            val part = distance(right, down)
            while (point < POINTS - 1 && part > 0 && point * step <= gone + part) {
                val share = (point * step - gone) / part
                pathX[point] = x + right * share
                pathY[point++] = y + down * share
            }
            gone += part
        }
        while (point < POINTS) {
            pathX[point] = path.x[path.size - 1] / places.keyWidth
            pathY[point++] = path.y[path.size - 1] / places.keyHeight
        }
        for (letter in 0 until LETTERS) {
            for (i in 0 until POINTS) toPath[letter * POINTS + i] = squared(pathX[i] - letterX[letter], pathY[i] - letterY[letter])
            for (other in 0 until LETTERS) between[letter * LETTERS + other] = distance(letterX[letter] - letterX[other], letterY[letter] - letterY[other])
        }
        return length
    }

    private fun compare(start: Int, length: Float) {
        val count = readLetters(start)
        var wanted = 0f
        for (i in 1 until count) wanted += between[letters[i - 1] * LETTERS + letters[i]]
        // Corners are cut, and a finger goes too far
        if (wanted > length * MOST_CUT + ANY_CUT || length > wanted * MOST_CUT + ANY_CUT) return
        val worst = if (found < MOST) Float.NEGATIVE_INFINITY else bestScores[MOST - 1]
        val common = commonness(start) * COMMON
        if (common <= worst) return
        // Where it begins and ends says more than the way in between
        val ends = toPath[letters[0] * POINTS] + toPath[letters[count - 1] * POINTS + POINTS - 1]
        var misfit = missed(count) + ends * ENDS + abs(wanted - length) * LENGTH
        if (misfit > WORST_FIT || common - misfit <= worst) return
        val most = minOf(WORST_FIT, common - worst)
        misfit += strayed(count, wanted, (most - misfit) / SHAPE) * SHAPE
        if (misfit < most) keep(start, common - misfit)
    }

    /** How far the path passes by the letters, in their order: the sum of the squares. */
    private fun missed(count: Int): Float {
        for (i in 0 until POINTS) costs[i] = toPath[letters[0] * POINTS]
        for (k in 1 until count) {
            val row = letters[k] * POINTS
            var least = Float.MAX_VALUE
            for (i in 0 until POINTS) {
                least = minOf(least, costs[i] + toPath[row + i])
                costs[i] = least
            }
        }
        return costs[POINTS - 1]
    }

    /**
     * How far the path is from that of the word, point by point: the mean of the squares. One of them may be a little ahead,
     * or a corner that was cut would count against everything behind it.
     * @param most from there on it does not matter how much it is
     */
    private fun strayed(count: Int, wanted: Float, most: Float): Float {
        walk(count, wanted)
        // The least sum up to a point of the path and each point of the word, which has its place behind the one before it
        costs.fill(Float.MAX_VALUE)
        costs[0] = 0f
        for (i in 0 until POINTS) {
            val from = maxOf(0, i - MOST_AHEAD)
            var both = costs[from]
            var onlyWord = Float.MAX_VALUE
            var least = Float.MAX_VALUE
            for (j in from..minOf(POINTS - 1, i + MOST_AHEAD)) {
                val onlyPath = costs[j + 1]
                onlyWord = minOf(both, onlyPath, onlyWord) + squared(pathX[i] - wordX[j], pathY[i] - wordY[j])
                costs[j + 1] = onlyWord
                both = onlyPath
                least = minOf(least, onlyWord)
            }
            if (least > most * POINTS) return most
            costs[from] = Float.MAX_VALUE
        }
        return costs[POINTS] / POINTS
    }

    /** Puts points at equal distances on the way from letter to letter. */
    private fun walk(count: Int, wanted: Float) {
        val step = wanted / (POINTS - 1)
        var point = 0
        var gone = 0f
        for (i in 1 until count) {
            val from = letters[i - 1]
            val to = letters[i]
            val part = between[from * LETTERS + to]
            while (point < POINTS && (point * step <= gone + part || i == count - 1)) {
                val share = (point * step - gone) / part
                wordX[point] = letterX[from] + (letterX[to] - letterX[from]) * share
                wordY[point++] = letterY[from] + (letterY[to] - letterY[from]) * share
            }
            gone += part
        }
    }

    private fun keep(start: Int, score: Float) {
        var at = if (found < MOST) found++ else MOST - 1
        while (at > 0 && bestScores[at - 1] < score) {
            best[at] = best[at - 1]
            bestScores[at] = bestScores[at - 1]
            at--
        }
        best[at] = start
        bestScores[at] = score
    }

    private fun commonness(start: Int): Int {
        var at = start
        while (table[at] != SPACE) at++
        var number = 0
        while (++at < table.size && table[at] != NEW_LINE) number = number * 10 + (table[at] - '0'.code.toByte())
        return number
    }

    private fun textAt(start: Int): String {
        var end = start
        while (table[end] != SPACE) end++
        return String(table, start, end - start, Charsets.US_ASCII)
    }

    private fun squared(right: Float, down: Float) = right * right + down * down
    private fun distance(right: Float, down: Float) = sqrt(squared(right, down))

    private companion object {
        const val NEW_LINE = '\n'.code.toByte()
        const val SPACE = ' '.code.toByte()
        const val LETTERS = 26
        const val LONGEST = 30
        const val MOST = 8
        const val POINTS = 48

        /** In keys: how far from its first and last letters a word may begin and end. */
        const val FARTHEST_END = 1.6f

        /** How much longer one of the two paths may be: as a part of it, and in keys. */
        const val MOST_CUT = 1.3f
        const val ANY_CUT = 1.5f

        /** How many points one of them may be ahead. */
        const val MOST_AHEAD = 2

        // What counts how much. Tried out with GlideTest: the numbers on both sides of these do worse
        const val COMMON = 0.065f
        const val SHAPE = 12f
        const val LENGTH = 0.5f
        const val ENDS = 1.5f

        /** A path that fits no word better than this was no word. */
        const val WORST_FIT = 14f

        /** What is so much less likely than the first is not worth showing. */
        const val LESS_LIKELY = 7f
    }
}
