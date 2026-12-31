package com.eggfine.fanstype.ime

import com.eggfine.fanstype.engine.EngineKey
import com.eggfine.fanstype.engine.EngineOutput
import com.eggfine.fanstype.engine.InputEngine
import com.eggfine.fanstype.engine.NextWords
import java.time.LocalDateTime

/** What the controller needs from the text field and the screen. Implemented by [FansTypeService], and by a fake in tests. */
interface Editor {
    fun commitText(text: String)
    fun setComposingText(text: String)

    /** Leaves the composing text in the field as ordinary text. */
    fun finishComposing()
    fun deleteBackward()
    fun performEnter()
    fun showCandidates(candidates: List<String>)

    /** What the user may want to type next, while nothing is composed. */
    fun showSuggestions(suggestions: List<String>)

    /** See [EngineOutput.readings]. */
    fun showReadings(readings: List<String>)

    /** The text in front of the cursor, at most so many characters. */
    fun textBefore(length: Int): String

    /** Puts [text] in the place of so many characters in front of the cursor. */
    fun replaceBefore(length: Int, text: String)
}

/** What the keyboard offers behind a word or a sum. */
class Suggester(
    private val nextWords: NextWords?, private val english: English? = null, private val now: () -> LocalDateTime = LocalDateTime::now,
) {
    fun completions(word: String) = english?.completions(word).orEmpty()

    /**
     * @param text what was typed last
     * @param isTraditional whether it is in traditional characters. The next words are known in simplified ones only.
     */
    fun after(text: String, isTraditional: Boolean = false) =
        if (isTraditional) datesFor(inSimplified(text), now()).map(::inTraditional) else nextWords?.after(text).orEmpty().withDates(datesFor(text, now()))
}

/** Connects the engine and the text field. Contains no Android code, so it runs in plain unit tests. */
class InputController(engine: InputEngine, private val editor: Editor) {
    var engine = engine
        set(value) {
            finish()
            field = value
            value.setPrivate(isPrivate)
            value.setTraditional(traditional)
        }

    /** Whether the user wants Chinese; otherwise keys are typed as they are. */
    var chinese = true
        set(value) {
            // What is being composed was meant as letters, or the user would have chosen a candidate
            if (!value && composing) apply(engine.process(EngineKey.Enter))
            field = value
            dropSuggestions()
        }

    /** Whether Chinese comes in traditional characters. */
    var traditional = false
        set(value) {
            if (field == value) return
            field = value
            val output = engine.setTraditional(value)
            if (composing) apply(output) else dropSuggestions()
        }

    /** Whether keys currently go to the engine. */
    val usesEngine get() = chinese && !bypassEngine

    var composing = false
        private set

    /** Null when the user wants no suggestions. */
    var suggester: Suggester? = null
        set(value) {
            field = value
            suggest(emptyList())
        }
    private var suggestions = emptyList<String>()

    /** What was typed last without a break, to look for what follows it. */
    private var lately = ""

    /** The English word in front of the cursor while it is being typed. The [suggestions] are then for the whole of it. */
    private var word = ""

    /** Whether the space in front of the cursor came with a suggestion. A full stop takes its place. */
    private var hasOwnSpace = false

    /** Whether the field takes no Chinese, whatever the user wants. */
    var bypassEngine = false
        private set

    /** Whether nothing that is typed may be remembered. */
    var isPrivate = false
        private set

    /**
     * @param bypassEngine true for passwords: what is typed there must never reach an engine that learns words.
     * @param isPrivate true for passwords as well, and when the app asks not to learn, for example in a private browser tab.
     */
    fun start(bypassEngine: Boolean, isPrivate: Boolean = false) {
        finish()
        this.bypassEngine = bypassEngine
        this.isPrivate = isPrivate
        engine.setPrivate(isPrivate)
    }

    fun finish() {
        if (composing) editor.finishComposing()
        composing = false
        engine.reset()
        editor.showCandidates(emptyList())
        editor.showReadings(emptyList())
        dropSuggestions()
    }

    /** For a text that has changed without the keyboard, or when the user wants to see something else. */
    fun dropSuggestions() {
        lately = ""
        word = ""
        hasOwnSpace = false
        suggest(emptyList())
    }

    /** Drops the word that is being composed. */
    fun clear() {
        if (composing) editor.setComposingText("")
        finish()
    }

    fun onKey(key: EngineKey) {
        if (usesEngine) {
            val output = engine.process(key)
            apply(output)
            if (output.handled) return suggestAfter(output.commit)
        }
        if (!chinese && !bypassEngine && typeEnglish(key)) return
        type(key)
        suggestAfter(if (key is EngineKey.Character) key.text else (key as? EngineKey.Symbol)?.text.orEmpty())
    }

    /** Returns whether that was all there is to do. */
    private fun typeEnglish(key: EngineKey): Boolean {
        val typed = (key as? EngineKey.Character)?.text
        val replacesSpace = hasOwnSpace && typed != null && typed in ".,!?;:)"
        hasOwnSpace = false
        val old = word
        word = ""
        if (replacesSpace && editor.textBefore(1) == " ") {
            suggest(emptyList())
            editor.replaceBefore(1, typed!!)
            return true
        }
        val suggester = suggester ?: return false
        when {
            typed != null && typed.all(::isInWord) -> {
                // The cursor may be behind letters that were there before
                val before = old.ifEmpty { editor.textBefore(LONGEST_WORD).takeLastWhile(::isInWord) }
                editor.commitText(typed)
                word = before + typed
            }
            key == EngineKey.Backspace && old.isNotEmpty() -> {
                editor.deleteBackward()
                word = old.dropLast(1)
            }
            else -> return false
        }
        suggest(if (word.length < LONGEST_WORD) suggester.completions(word) else emptyList())
        return true
    }

    private fun isInWord(character: Char) = character in 'a'..'z' || character in 'A'..'Z' || character == '\''

    /** Without the engine. */
    private fun type(key: EngineKey) {
        when (key) {
            is EngineKey.Character -> editor.commitText(key.text)
            is EngineKey.Symbol -> editor.commitText(key.text)
            is EngineKey.Letters, EngineKey.Separator -> Unit // mean nothing without the engine
            EngineKey.Space -> editor.commitText(" ")
            EngineKey.Backspace -> editor.deleteBackward()
            EngineKey.Enter -> editor.performEnter()
        }
    }

    /** Also one of the suggestions, when these are shown instead. */
    fun selectCandidate(index: Int) {
        if (composing) {
            val output = engine.selectCandidate(index)
            apply(output)
            return suggestAfter(output.commit)
        }
        val suggestion = suggestions.getOrNull(index) ?: return
        if (word.isNotEmpty()) return complete(suggestion)
        editor.commitText(suggestion)
        suggestAfter(suggestion)
    }

    /** Something to type with one tap that has nothing to do with what is in the field, such as a text that was just copied. */
    fun offer(text: String) {
        if (composing) return
        word = ""
        suggest(listOf(text))
    }

    /** Writes the word in full, unless the cursor has moved away from it. */
    private fun complete(suggestion: String) {
        val isThere = editor.textBefore(word.length) == word
        if (isThere) editor.replaceBefore(word.length, "$suggestion ")
        dropSuggestions()
        hasOwnSpace = isThere
    }

    private fun suggestAfter(typed: String) {
        // The next word may be on its way
        if (!composing || typed.isNotEmpty()) lately = if (typed.isEmpty()) "" else (lately + typed).takeLast(LONGEST_CONTEXT)
        val suggester = suggester
        suggest(
            when {
                suggester == null || composing || typed.isEmpty() -> emptyList()
                // A sum is typed key by key, maybe with the cursor moved in between, so the text field knows better
                typed.last() in "=＝" && (usesEngine || !isPrivate) ->
                    resultsFor(editor.textBefore(LONGEST_SUM)).map { if (traditional) inTraditional(it) else it }
                usesEngine -> suggester.after(lately, traditional)
                else -> emptyList()
            },
        )
    }

    private fun suggest(new: List<String>) {
        if (new.isEmpty() && suggestions.isEmpty()) return
        suggestions = new
        editor.showSuggestions(new)
    }

    fun pickReading(index: Int) {
        if (composing) apply(engine.pickReading(index))
    }

    fun isLearned(index: Int) = composing && engine.isLearned(index)

    /** Only after [isLearned]. The word stays in the list when the dictionary has it as well. */
    fun forgetCandidate(index: Int) {
        if (isLearned(index)) apply(engine.forget(index))
    }

    fun moreCandidates(from: Int, count: Int) = if (composing) engine.candidates(from, count) else emptyList()

    private fun apply(output: EngineOutput) {
        if (output.commit.isNotEmpty()) {
            // Committing also replaces the composing text.
            editor.commitText(output.commit)
            composing = false
        }
        if (output.composition.isNotEmpty() || composing) {
            editor.setComposingText(output.composition)
            composing = output.composition.isNotEmpty()
        }
        editor.showCandidates(output.candidates)
        editor.showReadings(output.readings)
    }

    private companion object {
        const val LONGEST_CONTEXT = 12
        const val LONGEST_WORD = 30
    }
}
