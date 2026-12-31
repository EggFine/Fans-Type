package com.eggfine.fanstype.engine

import java.io.IOException

/** What librime writes above the words, in lines that begin with this. */
private const val META = "#@"

/** The dictionary that the words belong to, the same for each [Spelling]: a word there is spelled in the syllables of this one. */
private val HEADER = listOf("$META/db_name\trime_ice", "$META/db_type\tuserdb")

/** How many words have ever been chosen. More than anyone could type would damage how the words here are counted. */
private val TICK = Regex("""$META/tick\t\d{1,12}""")

/** Syllables with a space behind each, the word, and how often and when it was chosen. */
private val WORD = Regex("""[^\t]+ \t[^\t]+\tc=(-?\d+) d=\S+ t=\d+""")

/**
 * How many words there are in a text from [RimeEngine.exportWords], without those that the user has forgotten again.
 * @throws IOException when it is something else
 */
fun countWords(words: ByteArray): Int {
    val lines = words.decodeToString().lines()
    val header = lines.takeWhile { it.startsWith("#") }
    if (!header.containsAll(HEADER) || header.none(TICK::matches)) throw IOException("no learned words")
    return lines.count { line -> WORD.matchEntire(line)?.let { !it.groupValues[1].startsWith("-") } == true }
}
