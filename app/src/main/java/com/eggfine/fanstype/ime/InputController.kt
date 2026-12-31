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
}

/** What the keyboard offers behind a word or a sum. */
class Suggester(private val nextWords: NextWords?, private val now: () -> LocalDateTime = LocalDateTime::now) {
    /** @param text what was typed last */
    fun after(text: String) = nextWords?.after(text).orEmpty().withDates(datesFor(text, now()))
}

/** Connects the engine and the text field. Contains no Android code, so it runs in plain unit tests. */
class InputController(engine: InputEngine, private val editor: Editor) {
    var engine = engine
        set(value) {
            finish()
            field = value
            value.setPrivate(isPrivate)
        }

    /** Whether the user wants Chinese; otherwise keys are typed as they are. */
    var chinese = true
        set(value) {
            // What is being composed was meant as letters, or the user would have chosen a candidate
            if (!value && composing) apply(engine.process(EngineKey.Enter))
            field = value
            dropSuggestions()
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
        type(key)
        suggestAfter(if (key is EngineKey.Character) key.text else (key as? EngineKey.Symbol)?.text.orEmpty())
    }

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
        editor.commitText(suggestion)
        suggestAfter(suggestion)
    }

    /** Something to type with one tap that has nothing to do with what is in the field, such as a text that was just copied. */
    fun offer(text: String) {
        if (!composing) suggest(listOf(text))
    }

    private fun suggestAfter(typed: String) {
        // The next word may be on its way
        if (!composing || typed.isNotEmpty()) lately = if (typed.isEmpty()) "" else (lately + typed).takeLast(LONGEST_CONTEXT)
        val suggester = suggester
        suggest(
            when {
                suggester == null || composing || typed.isEmpty() -> emptyList()
                // A sum is typed key by key, maybe with the cursor moved in between, so the text field knows better
                typed.last() in "=＝" && (usesEngine || !isPrivate) -> resultsFor(editor.textBefore(LONGEST_SUM))
                usesEngine -> suggester.after(lately)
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
    }
}
