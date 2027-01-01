package com.eggfine.fanstype.ime

import com.eggfine.fanstype.settings.Typed
import java.time.LocalDate

/**
 * Counts in memory what is typed, until [take]. Keeps nothing of the text.
 * @param today the days since 1970 where the user is
 */
class TypingCounter(private val today: () -> Long = { LocalDate.now().toEpochDay() }) {
    private var days = mutableMapOf<Long, Typed>()
    private var last: Long? = null

    /** Whether the last character was a letter: the next one belongs to the same word then. */
    var isInWord = false
        private set

    /** While what arrives was not typed. */
    var isPaused = false

    /**
     * To be called with every key.
     * @param text what it has added to the field, empty for one that deletes or only adds to a word that is being composed
     * @param now in milliseconds of a clock that nobody can set
     */
    fun type(text: String, now: Long) {
        if (isPaused) return
        var characters = 0
        var words = 0
        text.codePoints().forEach { character ->
            val isHan = Character.UnicodeScript.of(character) == Character.UnicodeScript.HAN
            val isLetter = !isHan && (Character.isLetter(character) || isInWord && character == '\''.code)
            if (isHan) characters++
            if (isLetter && !isInWord) words++
            isInWord = isLetter
        }
        // Who stops for longer does something else
        val spent = last?.let { now - it }?.takeIf { it in 0..LONGEST_PAUSE } ?: 0
        last = now
        val new = Typed(characters, words, spent)
        if (new != Typed()) days.merge(today(), new, Typed::plus)
    }

    /** When what comes next stands somewhere else. */
    fun endWord() {
        isInWord = false
    }

    /** What was counted since the last time, by the day. */
    fun take(): Map<Long, Typed> = days.also { days = mutableMapOf() }

    private companion object {
        const val LONGEST_PAUSE = 5000L
    }
}
