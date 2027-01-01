package com.eggfine.fanstype.ime

import android.view.inputmethod.InputConnection
import java.text.BreakIterator

/**
 * Empties the field in front of the cursor. To be created before Backspace deletes something, so that this can be brought
 * back as well.
 * @param selected what is selected, which Backspace deletes
 */
class Clearing(connection: InputConnection, selected: CharSequence?) {
    private val before = textBeforeCursor(connection)?.plus(selected ?: "").orEmpty()

    /**
     * Returns what is gone since this was created. Nothing goes when the app does not say what is there.
     * @param connection may be another one: some apps start the input again whenever the text changes
     */
    fun clear(connection: InputConnection): String {
        val text = textBeforeCursor(connection) ?: return ""
        val deleted = deletedSince(before, text)
        val now = wholeCharacters(text, MOST)
        if (now.isNotEmpty()) connection.deleteSurroundingText(now.length, 0)
        return now + deleted
    }

    private fun textBeforeCursor(connection: InputConnection) = connection.getTextBeforeCursor(MOST + LONGEST_CHARACTER, 0)?.toString()

    companion object {
        /** Of a longer text the rest stays. It has to pass between the processes at once. */
        const val MOST = 10_000

        /** An emoji can consist of a dozen parts. */
        private const val LONGEST_CHARACTER = 32
    }
}

/** The last [most] of the text, or a little less, as the first character may be an emoji that would be split. */
internal fun wholeCharacters(text: String, most: Int): String {
    if (text.length <= most) return text
    val characters = BreakIterator.getCharacterInstance()
    characters.setText(text)
    val from = text.length - most
    return text.substring(if (characters.isBoundary(from)) from else characters.following(from))
}

/**
 * What was at the end of the text [before] and is no longer there [now]. Both may lack their beginning, where they are
 * cut at some length. Empty when the text has changed in another way.
 */
internal fun deletedSince(before: String, now: String): String {
    if (now.isEmpty()) return before
    val missing = now.indices.firstOrNull { now.regionMatches(it, before, 0, now.length - it) } ?: return ""
    return before.substring(now.length - missing)
}

/** How many characters a reader sees. */
internal fun countCharacters(text: String): Int {
    val characters = BreakIterator.getCharacterInstance()
    characters.setText(text)
    return generateSequence { characters.next().takeIf { it != BreakIterator.DONE } }.count()
}
