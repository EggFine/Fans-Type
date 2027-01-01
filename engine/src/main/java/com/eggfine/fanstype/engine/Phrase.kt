package com.eggfine.fanstype.engine

/** A text of the user's own. It is the first candidate for its [shortcut], letters from a to z that need not be Pinyin. */
data class Phrase(val shortcut: String, val text: String)

/** The phrases as librime reads them: text, letters and a weight in each line. Those with the same shortcut keep their order. */
internal fun phraseTable(phrases: List<Phrase>, spelling: Spelling = Spelling.FULL) = buildString {
    append("# no comment\n") // exactly this turns comments off: a phrase may begin with # as well
    phrases.forEachIndexed { index, (letters, text) ->
        val shortcuts = when (spelling) {
            Spelling.STROKE -> strokesFor(letters)
            Spelling.ZHUYIN -> zhuyinFor(letters)
            // On nine or fourteen keys also by the letters themselves, for a keyboard that is connected to the phone
            else -> listOf(spelling.keysFor(letters), letters).distinct()
        }
        val line = text.map { if (it.isISOControl()) ' ' else it }.joinToString("")
        for (shortcut in shortcuts) append(line).append('\t').append(shortcut).append('\t').append(phrases.size - index).append('\n')
    }
}

/** The letters that stand for strokes everywhere are those of the schema as well. Nothing for a shortcut with others in it. */
private fun strokesFor(letters: String) = listOf(letters).filter { all -> all.all { it in "hspnz" } }

/**
 * The signs for the letters, by the names that the schema has for them. Y and W are I and U there. A shortcut is mostly made
 * of first letters, where Z may stand for Zh as well: sj is ㄙㄐ or ㄕㄐ, and zh is ㄓ or ㄗㄏ.
 */
private fun zhuyinFor(letters: String): List<String> {
    var all = listOf("" to 0) // what is typed, and how many of the letters that is for
    while (all.any { it.second < letters.length }) {
        all = all.flatMap { (typed, at) ->
            val letter = letters.getOrNull(at) ?: return@flatMap listOf(typed to at)
            val plain = typed + when (letter) { 'y' -> 'i'; 'w' -> 'u'; else -> letter } to at + 1
            if (letter !in "zcs") return@flatMap listOf(plain)
            val retroflex = typed + letter.uppercaseChar()
            listOf(plain, retroflex to at + 1) + if (letters.getOrNull(at + 1) == 'h') listOf(retroflex to at + 2) else emptyList()
        }.take(MOST_READINGS)
    }
    return all.map { it.first }.distinct()
}

private const val MOST_READINGS = 32
