package com.eggfine.fanstype.ime

import java.io.File
import java.util.Random
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlideTest {
    private val table = File("src/main/assets/english.txt").readBytes()
    private val glide = Glide(table)
    private val places = places()

    /** The usual keys of a phone that is 1080 pixels wide. */
    private fun places(width: Float = 108f, height: Float = 142f, gap: Float = 0f) = LetterPlaces(FloatArray(26), FloatArray(26), width, height).apply {
        for ((row, letters) in listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").withIndex()) for ((column, letter) in letters.withIndex()) {
            x[letter - 'a'] = (column + listOf(0.5f, 1f, 2f)[row]) * width + if (letter in "yuiophjklbnm") gap else 0f
            y[letter - 'a'] = (row + 0.5f) * height
        }
    }

    /** The words with at least three letters, the most common ones first. */
    private val words = String(table).lines().filter { it.isNotEmpty() }.sortedByDescending { it.substringAfter(' ').toInt() }
        .map { it.substringBefore(' ') }.filter { word -> word.count { it.isLetter() } >= 3 }

    /**
     * Leaves paths as a human might: aims beside the letters, goes too far at the end and where it turns back, cuts the
     * corners, and is slow in them and fast in between.
     * @param jitter how far beside a letter it aims, as the standard deviation across and down, in keys
     */
    private class Finger(seed: Long, private val jitter: Float = 1 / 3f) {
        private val random = Random(seed)
        private fun noise(size: Float) = (random.nextGaussian() * size).toFloat()

        fun slideOver(word: String, places: LetterPlaces): GlidePath {
            val letters = word.lowercase().filter { it in 'a'..'z' }.map { it - 'a' }.let { all -> all.filterIndexed { i, letter -> i == 0 || all[i - 1] != letter } }
            val x = letters.map { places.x[it] / places.keyWidth + noise(jitter) }.toFloatArray()
            val y = letters.map { places.y[it] / places.keyHeight + noise(jitter) }.toFloatArray()
            for (i in 1 until x.size) {
                val right = x[i] - x[i - 1]
                val down = y[i] - y[i - 1]
                val isEnd = i == x.size - 1
                if (!isEnd && right * (x[i + 1] - x[i]) + down * (y[i + 1] - y[i]) > 0) continue
                val tooFar = random.nextFloat() * 0.35f / hypot(right, down).coerceAtLeast(0.01f)
                x[i] += right * tooFar
                y[i] += down * tooFar
            }
            val way = ArrayList<Pair<Float, Float>>()
            for (i in 1 until x.size) {
                val steps = (6 + hypot(x[i] - x[i - 1], y[i] - y[i - 1]) * (3 + 2 * random.nextFloat())).toInt()
                for (step in 0 until steps) {
                    val time = step / steps.toFloat()
                    val share = 0.2f * time + 0.8f * time * time * (3 - 2 * time)
                    way += x[i - 1] + (x[i] - x[i - 1]) * share to y[i - 1] + (y[i] - y[i - 1]) * share
                }
            }
            way += x.last() to y.last()
            val roundness = 3 + random.nextInt(3)
            return GlidePath().apply {
                for (i in way.indices) {
                    val reach = minOf(roundness, i, way.lastIndex - i)
                    val near = way.subList(i - reach, i + reach + 1)
                    add((near.map { it.first }.average().toFloat() + noise(0.02f)) * places.keyWidth, (near.map { it.second }.average().toFloat() + noise(0.02f)) * places.keyHeight)
                }
            }
        }
    }

    /** In percent: how often the word comes first, and among the first four. */
    private fun found(words: List<String>, finger: Finger, places: LetterPlaces = this.places, rounds: Int = 4): Pair<Float, Float> {
        val positions = List(rounds) { words }.flatten().map { glide.words(finger.slideOver(it, places), places).indexOf(it) }
        fun percent(positions: List<Int>, count: Int) = positions.count { it in 0 until count } * 100f / positions.size
        return (percent(positions, 1) to percent(positions, 4)).also { println("first ${it.first} %, among four ${it.second} %") }
    }

    private fun assertFound(first: Int, amongFour: Int, found: Pair<Float, Float>) {
        assertTrue("first in ${found.first} %", found.first >= first)
        assertTrue("among four in ${found.second} %", found.second >= amongFour)
    }

    @Test
    fun findsCommonWordsOnTheWayOfAHand() = assertFound(85, 95, found(words.take(300), Finger(2027)))

    @Test
    fun findsLessCommonWordsAsWell() = assertFound(80, 93, found(words.subList(300, 1500), Finger(2028), rounds = 1))

    @Test
    fun aCarefulFingerIsUnderstoodAlmostAlways() = assertFound(92, 98, found(words.take(300), Finger(2029, jitter = 0.2f)))

    @Test
    fun theKeysMayBeElsewhere() {
        assertFound(85, 95, found(words.take(300), Finger(2030), places(gap = 400f)))
        assertFound(85, 95, found(words.take(300), Finger(2031), places(width = 240f, height = 100f)))
    }

    @Test
    fun isFastEnoughForTheLiftOfAFinger() {
        val finger = Finger(2032)
        val paths = words.take(600).map { finger.slideOver(it, places) }
        fun measure() = paths.map { path -> System.nanoTime().let { glide.words(path, places); (System.nanoTime() - it) / 1e6 } }
        measure()
        val times = measure().sorted()
        println("${times.average()} ms, the slowest ${times.last()} ms")
        assertTrue("${times.average()} ms", times.average() < 30)
    }

    /** Straight from letter to letter. */
    private fun straight(word: String) = GlidePath().apply {
        val letters = word.map { it - 'a' }
        for (i in 1 until letters.size) for (step in 0..10) {
            add(places.x[letters[i - 1]] + (places.x[letters[i]] - places.x[letters[i - 1]]) * step / 10, places.y[letters[i - 1]] + (places.y[letters[i]] - places.y[letters[i - 1]]) * step / 10)
        }
    }

    @Test
    fun apostrophesAndDoubleLettersLeaveNoTrace() {
        assertEquals("don't", glide.words(straight("dont"), places).first())
        assertEquals("hello", glide.words(straight("helo"), places).first())
        assertEquals("keyboard", glide.words(straight("keyboard"), places).first())
        val guesses = glide.words(straight("wel"), places)
        assertEquals("well", guesses.first())
        assertTrue("$guesses", "we'll" in guesses)
        assertEquals("to", glide.words(straight("to"), places).first())
        assertTrue("too" in glide.words(straight("to"), places))
    }

    @Test
    fun whatIsNoWordFindsNothing() {
        assertEquals(emptyList<String>(), glide.words(GlidePath(), places))
        assertEquals(emptyList<String>(), glide.words(GlidePath().apply { add(500f, 200f); add(500f, 200f) }, places).filter { it.length > 3 })
        assertEquals(emptyList<String>(), glide.words(straight("qpzmqpzmq"), places))
        assertEquals("far above the keys", emptyList<String>(), glide.words(GlidePath().apply { add(0f, -900f); add(900f, -900f) }, places))
    }

    @Test
    fun aVeryLongPathKeepsItsForm() {
        val path = GlidePath()
        for (i in 0..5000) path.add(i.toFloat(), 2f * i)
        assertTrue("${path.size}", path.size <= path.x.size)
        assertEquals(0f, path.x[0], 0f)
        assertEquals(5000f, path.x[path.size - 1], 16f)
        assertTrue((1 until path.size).all { path.x[it] > path.x[it - 1] && path.y[it] == 2 * path.x[it] })
    }
}
