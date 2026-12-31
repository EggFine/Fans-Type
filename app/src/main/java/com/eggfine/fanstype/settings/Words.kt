package com.eggfine.fanstype.settings

import java.util.BitSet
import java.util.regex.Pattern

/**
 * A text taken apart, to type only some of its words. Numbers, links, addresses and codes stay whole. Punctuation counts as a word, space does not.
 * @param boundaries where a word begins or ends in a text
 */
internal class Words(private val text: String, boundaries: (String) -> List<Int>) {
    private val places: List<IntRange>

    init {
        val cuts = BitSet()
        boundaries(text).forEach(cuts::set)
        for (part in wholeParts(text)) {
            cuts.clear(part.start, part.end)
            cuts.set(part.start)
            cuts.set(part.end)
        }
        cuts.set(0)
        cuts.set(text.length)
        val pieces = cuts.stream().toArray().toList().zipWithNext { from, to -> from until to }.filter { !isInvisible(text.substring(it)) }
        places = pieces.fold(ArrayList()) { all, piece ->
            // …… and —— are two characters each
            if (all.isNotEmpty() && isSameSign(all.last(), piece)) all[all.lastIndex] = all.last().first..piece.last else all += piece
            all
        }
    }

    val size get() = places.size
    val indices get() = places.indices

    operator fun get(index: Int) = text.substring(places[index])

    /** The words at these places in the order of the text. What stands between two neighbours, such as a space, is there as well, but nothing is added. */
    fun join(chosen: Set<Int>) = buildString {
        for (index in chosen.sorted()) {
            if (index - 1 in chosen) append(text, places[index - 1].last + 1, places[index].first)
            append(this@Words[index])
        }
    }

    private fun isSameSign(before: IntRange, piece: IntRange): Boolean {
        val sign = text.substring(piece)
        return before.last + 1 == piece.first && sign.none { it.isLetterOrDigit() } && text.substring(before).endsWith(sign)
    }

    private fun isInvisible(piece: String) = piece.all { it.isWhitespace() || it.isISOControl() || it.category == CharCategory.FORMAT }
}

// Without \w, \d and \s, which know more than ASCII on Android but not in unit tests. Nothing is looked for without a limit,
// or a long text without spaces takes a second: each place in it may be the beginning of an address.
private const val ACCENTED = "\u00C0-\u00D6\u00D8-\u00F6\u00F8-\u024F"
private const val START = "(?<![A-Za-z0-9$ACCENTED])"
private const val END = "(?![A-Za-z0-9])"
private const val MAIL = "$START[A-Za-z0-9][A-Za-z0-9._%+-]{0,63}+@[A-Za-z0-9-]{1,63}+(?:\\.[A-Za-z0-9-]{1,63}+){1,8}+"
private const val IN_LINK = "[A-Za-z0-9._~:/?#\\[\\]@!$&'()*+,;=%-]*(?<![.,;:!?'()\\[\\]])"

/** With or without https://, up to the first Chinese character, and not with the full stop behind it. */
private const val LINK = "$START(?:[A-Za-z][A-Za-z0-9+.-]{0,20}+://$IN_LINK|(?:[A-Za-z0-9-]{1,63}+\\.){1,8}(?:[a-z]{2,}|[A-Z]{2,})$END(?:[/:?#]$IN_LINK)?)"

/** 138 0000 0000, +86 13800000000, 0571-88888888, 400-800-8888, or the number of a bank card in groups of four. */
private const val SPACED_NUMBER =
    "(?:(?:\\+[0-9]{1,3}[ -]?|$START)(?:1[3-9][0-9][ -]?[0-9]{4}[ -]?[0-9]{4}|0[0-9]{2,3}[ -][0-9]{7,8}|[48]00[ -]?[0-9]{3,4}[ -]?[0-9]{3,4})(?:-[0-9]{1,6})?" +
        "|$START[0-9]{4}(?: [0-9]{4}){3,4}(?: [0-9]{1,3})?)$END"

/** A1B2-33, 3#1002, 10:30, 2026/12/31, 1,280.50, 50%. Also a word without digits, which is not kept whole. */
private const val CODE =
    "$START[A-Za-z0-9]++(?:(?:[_#-]|(?<=[0-9])[.:/](?=[0-9])|(?<=[0-9]),(?=[0-9]{3}(?![0-9])))[A-Za-z0-9]++)*+%?"

private val whole = Pattern.compile("($MAIL)|($LINK)|$SPACED_NUMBER|$CODE")

private class Part(val start: Int, val end: Int, val text: String, val isMail: Boolean, val isLink: Boolean)

/** Whether there is an accent, or what makes an emoji of a digit. */
private fun goesOn(text: String, end: Int): Boolean {
    val next = text.getOrNull(end) ?: return false
    return next.category == CharCategory.NON_SPACING_MARK || next.category == CharCategory.ENCLOSING_MARK || next in '\u00C0'..'\u024F' && next.isLetter()
}

/** One matcher for all of them: Regex.findAll makes a new one each time, and copies the text for it on Android. */
private fun wholeParts(text: String) = sequence {
    val matcher = whole.matcher(text)
    while (matcher.find()) yield(Part(matcher.start(), matcher.end(), matcher.group(), matcher.start(1) >= 0, matcher.start(2) >= 0))
}.filter { !goesOn(text, it.end) }.filter { part -> part.isMail || part.isLink || part.text.any { it in '0'..'9' } }

/** Whether it is worth a button: not for a single number, link or word. */
internal fun canTakeApart(text: String): Boolean {
    val trimmed = text.trim()
    return trimmed.length > SHORTEST && !whole.matcher(trimmed).matches()
}

private const val SHORTEST = 4

/** Not for the name of a file, which looks like one. */
internal fun hasLink(text: String) = wholeParts(text).any { it.isLink && ('/' in it.text || it.text.startsWith("www.")) }

/** A number that somebody may want to type again, such as that of a phone, a parcel or a login, but not the time or a small amount. */
internal fun hasNumber(text: String) = wholeParts(text).any { !it.isMail && !it.isLink && it.text.length > 3 && ':' !in it.text }
