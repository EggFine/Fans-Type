package com.eggfine.fanstype.engine

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.charset.Charset

/** Why no words could be taken from a file. */
enum class WordFileProblem {
    /** It is in a format of its own, like the dictionaries of other keyboards. */
    NO_TEXT,
    NO_WORDS,

    /** There are as many imported words as there may be. */
    FULL,
}

class WordFileException(val problem: WordFileProblem) : IOException("$problem")

/**
 * What was in a file, the likely words first.
 * @property leftOut how many entries there were besides, without empty lines and comments
 * @property isCut whether the file goes on behind what was read of it
 */
internal class WordFile(val words: List<SpelledWord>, val leftOut: Int, val isCut: Boolean)

/** About a million words, of which [ImportedWords.MOST] are taken. */
private const val MOST_BYTES = 20 shl 20

/** What is longer is a sentence. */
private const val LONGEST_WORD = 20
private const val SAMPLE = 1 shl 16

/** Between the parts of a line, wide spaces as well. */
private val GAP = Regex("[\\s,，、。;；|\u00a0\u3000]+")
private val NUMBER = Regex("""\d{1,15}(\.\d{1,6})?""")

/**
 * Reads a text with a word in each line, or several, with their Pinyin and how common they are beside them or not, in any
 * order: that is what other keyboards export, and the dictionaries of Rime as well.
 * @param room how many words to take
 * @throws WordFileException when there are none
 * @throws IOException when it cannot be read
 */
internal fun wordsIn(input: InputStream, readings: Readings, room: Int): WordFile {
    val bytes = input.readUpTo(MOST_BYTES + 1)
    val size = minOf(bytes.size, MOST_BYTES)
    val charset = charsetOf(bytes, size) ?: throw WordFileException(WordFileProblem.NO_TEXT)
    val weights = LinkedHashMap<Entry, Double>()
    var leftOut = 0
    var isHeader: Boolean? = null // of a dictionary of Rime, which begins behind it. Null until the first line that says something
    ByteArrayInputStream(bytes, 0, size).reader(charset).forEachLine { raw ->
        val line = raw.trim { it.isWhitespace() || it == '\uFEFF' }
        if (line.isEmpty() || line.startsWith('#')) return@forEachLine
        if (isHeader != false) {
            val wasHeader = isHeader == true
            isHeader = if (wasHeader) line != "..." else line == "---"
            if (wasHeader || isHeader == true) return@forEachLine
        }
        val (found, weight) = entriesIn(line, readings)
        for (entry in found) if (entry == null || entry in weights || weights.size >= room) leftOut++ else weights[entry] = weight
    }
    if (weights.isEmpty()) throw WordFileException(WordFileProblem.NO_WORDS)
    val words = weights.entries.sortedByDescending { it.value }.map { (entry, _) -> SpelledWord(entry.text, entry.syllables.toIntArray()) }
    return WordFile(words, leftOut, isCut = bytes.size > size)
}

private data class Entry(val text: String, val syllables: List<Int>)

/** With null for each that is no word, and how common they are. */
private fun entriesIn(line: String, readings: Readings): Pair<List<Entry?>, Double> {
    val parts = line.split(GAP).filter { it.isNotEmpty() }
    val (texts, others) = parts.partition { part -> part.codePoints().anyMatch(::isHan) }
    val (numbers, spelled) = others.partition(NUMBER::matches)
    val weight = numbers.lastOrNull()?.toDouble() ?: 0.0
    if (texts.isEmpty() || texts.size > 1 && spelled.isNotEmpty()) return listOf(null) to weight // which of them would it be?
    val syllables = readings.syllablesOf(spelled.flatMap { it.split('\'', '’', '-', '_') }.filter { it.isNotEmpty() })
    return texts.map { text ->
        val letters = text.codePoints().filter { it != Readings.DOT }.toArray()
        // The dictionary has every character by itself
        if (letters.size !in 2..LONGEST_WORD || letters.any { !isHan(it) && it !in 'A'.code..'Z'.code }) return@map null
        (syllables?.takeIf { it.size == letters.size } ?: readings.read(text))?.let { Entry(text, it.asList()) }
    } to weight
}

internal fun isHan(character: Int) = Character.UnicodeScript.of(character) == Character.UnicodeScript.HAN

/** Null when this is no text. */
private fun charsetOf(bytes: ByteArray, size: Int): Charset? {
    fun startsWith(vararg mark: Int) = size >= mark.size && mark.indices.all { bytes[it] == mark[it].toByte() }
    val sample = minOf(size, SAMPLE)
    val marked = when {
        startsWith(0xef, 0xbb, 0xbf) -> Charsets.UTF_8
        startsWith(0xff, 0xfe) -> Charsets.UTF_16LE
        startsWith(0xfe, 0xff) -> Charsets.UTF_16BE
        else -> null
    }
    val likely = when {
        marked != null -> marked
        (0 until sample).any { bytes[it].toInt() == 0 } -> // as in every end of a line there
            listOf(Charsets.UTF_16LE, Charsets.UTF_16BE).maxBy { charset -> String(bytes, 0, sample, charset).count { it < '\u007f' } }
                .takeIf { charset -> String(bytes, 0, sample, charset).let { text -> text.count(::isUsual) >= text.length * 0.9 } } ?: return null
        isUtf8(bytes, size) -> Charsets.UTF_8
        else -> Charset.forName("GB18030")
    }
    val text = String(bytes, 0, sample, likely)
    return likely.takeIf { text.none { it < ' ' && it !in "\t\n\r\u000b\u000c\u001a" } && text.count { it == '\uFFFD' } <= text.length / 20 }
}

/** In a Chinese text. */
private fun isUsual(character: Char) = character < '\u0250' || character in '\u2000'..'\u206f' || character in '\u3000'..'\u303f' ||
    character in '\uff00'..'\uffef' || character.isSurrogate() || isHan(character.code)

/** Whether nearly all that is not ASCII is UTF-8. A damaged character or two do not make it another encoding. */
private fun isUtf8(bytes: ByteArray, size: Int): Boolean {
    var good = 0
    var bad = 0
    var at = 0
    while (at < size) {
        val first = bytes[at++].toInt() and 0xff
        if (first < 0x80) continue
        val more = when (first) {
            in 0xc2..0xdf -> 1
            in 0xe0..0xef -> 2
            in 0xf0..0xf4 -> 3
            else -> 0
        }
        val isWhole = more > 0 && (0 until more).all { at + it < size && bytes[at + it].toInt() and 0xc0 == 0x80 }
        if (isWhole) good++ else bad++
        if (isWhole) at += more
    }
    return bad * 20 <= good
}

private fun InputStream.readUpTo(most: Int): ByteArray {
    var bytes = ByteArray(1 shl 16)
    var size = 0
    while (size < most) {
        if (size == bytes.size) bytes = bytes.copyOf(minOf(most, size * 2))
        val count = read(bytes, size, minOf(bytes.size, most) - size)
        if (count < 0) break
        size += count
    }
    return bytes.copyOf(size)
}
