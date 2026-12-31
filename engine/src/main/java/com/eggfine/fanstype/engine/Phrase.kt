package com.eggfine.fanstype.engine

/** A text of the user's own. It is the first candidate for its [shortcut], letters from a to z that need not be Pinyin. */
data class Phrase(val shortcut: String, val text: String)

/** The phrases as librime reads them: text, letters and a weight in each line. Those with the same shortcut keep their order. */
internal fun phraseTable(phrases: List<Phrase>, spelling: Spelling = Spelling.FULL) = buildString {
    append("# no comment\n") // exactly this turns comments off: a phrase may begin with # as well
    phrases.forEachIndexed { index, (letters, text) ->
        val shortcut = if (spelling == Spelling.NINE_KEYS) Spelling.nineKeysFor(letters) else letters
        val line = text.map { if (it.isISOControl()) ' ' else it }.joinToString("")
        append(line).append('\t').append(shortcut).append('\t').append(phrases.size - index).append('\n')
    }
}
