package com.eggfine.fanstype.ime

import com.eggfine.fanstype.engine.EngineKey
import com.eggfine.fanstype.engine.EngineOutput
import com.eggfine.fanstype.engine.InputEngine
import com.eggfine.fanstype.engine.NextWords
import com.eggfine.fanstype.engine.Pin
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
    fun textAfter(length: Int): String
    val hasSelection: Boolean

    /** What the field wants of a word behind this text, which is not there yet. */
    fun capitalsBehind(text: String) = Capitals.NONE

    /** Puts [text] in the place of so many characters in front of the cursor. */
    fun replaceBefore(length: Int, text: String)

    /** The same for a word that was typed already, but has turned out to be another one. */
    fun correctBefore(length: Int, text: String)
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
            value.setPins(pins)
        }

    /** Whether the user wants Chinese; otherwise keys are typed as they are. */
    var chinese = true
        set(value) {
            // What is being composed was meant as letters, or the user would have chosen a candidate
            if (!value && composing) if (engine.composesText) apply(engine.process(EngineKey.Enter)) else clear()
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

    /** The words that the user has fixed to the first place. */
    var pins = emptyList<Pin>()
        set(value) {
            if (field == value) return
            field = value
            val output = engine.setPins(value)
            if (composing) apply(output)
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

    /** Null while there are no English words for nine keys. */
    @Volatile var english: NineKeyEnglish? = null

    /** These words among the candidates, by their position there. The engine does not know of them. */
    private var words = emptyMap<Int, String>()

    /** What was typed last without a break, to look for what follows it. */
    private var lately = ""

    /** The English word in front of the cursor while it is being typed. The [suggestions] are then for the whole of it. */
    private var word = ""

    /** Whether nothing follows that belongs to the [word]. */
    private var isAtEnd = true

    /** The word that was chosen last, if a space came with it. A full stop takes the place of that. */
    private var completed = ""

    /** What a finger has just written by sliding over the letters, with the spaces that came with it, and what it may have meant. */
    private var glided = ""
    private var guesses = emptyList<String>()

    /** Whether a space goes between Chinese and the letters or digits next to it. */
    var spacesOut = false

    /** What the last of these spaces was added to, and the space. It goes again with the last letter behind it. */
    private var spaced = ""

    /** What is left where the user has just deleted a space, maybe one of these. It does not come back then. */
    private var unspaced = ""

    /** How many characters in front of the cursor are still being composed. */
    private var composed = 0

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
        finish(isThere = false)
        this.bypassEngine = bypassEngine
        this.isPrivate = isPrivate
        engine.setPrivate(isPrivate)
    }

    /**
     * Ends the word as it is, without what means nothing as it is, such as strokes.
     * @param isThere whether the cursor is still behind the word. It may be in another field, where nothing may be taken away.
     */
    fun finish(isThere: Boolean = true) = end(keeps = engine.composesText || !isThere)

    private fun end(keeps: Boolean) {
        if (composing && !keeps) editor.setComposingText("")
        if (composing) editor.finishComposing()
        composing = false
        composed = 0
        words = emptyMap()
        engine.reset()
        editor.showCandidates(emptyList())
        editor.showReadings(emptyList())
        dropSuggestions()
    }

    /** For a text that has changed without the keyboard, or when the user wants to see something else. */
    fun dropSuggestions() {
        lately = ""
        word = ""
        completed = ""
        glided = ""
        suggest(emptyList())
    }

    /** Drops the word that is being composed. */
    fun clear() = end(keeps = false)

    /** @param marked the candidate that is taken when this key ends the word */
    fun onKey(key: EngineKey, marked: Int = 0) {
        if (glided.isNotEmpty() && changeGlided(key)) return
        if (spacesOut && !bypassEngine && key == EngineKey.Backspace && !composing)
            unspaced = editor.textBefore(3).let { if (it.endsWith(' ')) it.dropLast(1) else "" }
        if (composing && marked > 0 && engine.endsWord(key)) {
            selectCandidate(marked)
            if (key == EngineKey.Space || key == EngineKey.Enter) return
            if (key == EngineKey.Separator && !composing) return onKey(EngineKey.Character("'")) // there is nothing to separate any more
        }
        if (composing && 0 in words && (key == EngineKey.Space || key is EngineKey.Character && !key.isLetter || key is EngineKey.Symbol)) {
            selectCandidate(0) // without any Chinese, which the engine would choose
            if (key == EngineKey.Space) return
        }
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
        // Signs from a key that is held or from the panels as well, but not a whole text from there
        val typed = (key as? EngineKey.Character)?.text ?: (key as? EngineKey.Symbol)?.text?.takeIf { it.length == 1 }
        val old = word
        val withSpace = "$completed "
        word = ""
        completed = ""
        if (withSpace.length > 1 && typed != null && typed in ".,!?;:)" && editor.textBefore(withSpace.length) == withSpace) {
            suggest(emptyList())
            val next = editor.textAfter(1)
            editor.replaceBefore(1, if (next.isNotEmpty() && isOfWord(next.codePointAt(0))) "$typed " else typed)
            return true
        }
        val suggester = suggester ?: return false
        val isLetter = typed != null && typed.all(::isInWord)
        if (!isLetter && (key != EngineKey.Backspace || old.isEmpty())) return false
        // The cursor may be somewhere else by now, and behind letters that were there before
        val before = editor.textBefore(LONGEST_WORD).takeLastWhile(::isInWord)
        if (before != old || old.isEmpty()) isAtEnd = editor.textAfter(1).none(::isInWord)
        if (isLetter) commit(typed!!) else deleteBackward()
        word = if (isLetter) before + typed else before.dropLast(1)
        suggest(if (isAtEnd && word.length < LONGEST_WORD) suggester.completions(word) else emptyList())
        return true
    }

    private fun isInWord(character: Char) = character in 'a'..'z' || character in 'A'..'Z' || character == '\''

    /**
     * Writes the first of the [words] that a finger may have meant which slid over the letters, and offers the others. It is
     * written like one that was chosen in [complete], and apart from a word or a sign in front of it.
     */
    fun glide(words: List<String>, capitals: Capitals) {
        if (chinese || bypassEngine || composing || words.isEmpty()) return
        dropSuggestions()
        val before = editor.textBefore(LONGEST_WORD)
        val last = if (before.isEmpty()) ' '.code else before.codePointBefore(before.length)
        val needsSpace = isOfWord(last) || last.toChar() in ".,!?;:)" || spacesOut && isHan(last)
        // Shift does not know of this space, behind which a sentence may begin
        val behindSpace = if (needsSpace && capitals == Capitals.NONE) editor.capitalsBehind("$before ") else capitals
        guesses = words.map { it.with(behindSpace) }.distinct()
        val next = editor.textAfter(2)
        val isBeforeWord = next.isNotEmpty() && isOfWord(next.codePointAt(0))
        val text = (if (needsSpace) " " else "") + guesses.first() + if (isBeforeWord || getsSpace()) " " else ""
        editor.commitText(text)
        offerGuesses(text, guesses.first())
    }

    private fun offerGuesses(text: String, guess: String) {
        glided = text
        completed = if (text.endsWith(' ')) guess else ""
        suggest(guesses - guess)
    }

    /** Backspace takes the whole word away, once. The space bar adds nothing, as its space is there. Returns whether it was one of these. */
    private fun changeGlided(key: EngineKey): Boolean {
        val text = glided
        glided = ""
        val isMeant = key == EngineKey.Backspace || key == EngineKey.Space && text.endsWith(' ')
        if (!isMeant || editor.hasSelection || editor.textBefore(text.length) != text) return false
        if (key == EngineKey.Backspace) editor.replaceBefore(text.length, "")
        dropSuggestions()
        return true
    }

    /** Puts another guess in the place of the word, unless the cursor has moved away from it. */
    private fun replaceGlided(guess: String) {
        val old = glided
        if (editor.hasSelection || editor.textBefore(old.length) != old) return dropSuggestions()
        val text = (if (old.startsWith(' ')) " " else "") + guess + if (old.endsWith(' ')) " " else ""
        editor.correctBefore(old.length, text)
        offerGuesses(text, guess)
    }

    /** Without the engine. */
    private fun type(key: EngineKey) {
        when (key) {
            is EngineKey.Character -> commit(key.text)
            is EngineKey.Symbol -> commit(key.text)
            is EngineKey.Letters, EngineKey.Separator -> Unit // mean nothing without the engine
            EngineKey.Space -> editor.commitText(" ")
            EngineKey.Backspace -> deleteBackward()
            EngineKey.Enter -> editor.performEnter()
        }
    }

    /** Also one of the suggestions, when these are shown instead. */
    fun selectCandidate(index: Int) {
        if (composing) {
            val word = words[index]
            if (word != null) engine.reset() // or it would learn what the keys are in Chinese
            val output = if (word == null) engine.selectCandidate(inEngine(index)) else EngineOutput(handled = true, commit = word)
            apply(output)
            return suggestAfter(output.commit)
        }
        val suggestion = suggestions.getOrNull(index) ?: return
        if (glided.isNotEmpty()) return replaceGlided(suggestion)
        if (word.isNotEmpty()) return complete(suggestion)
        commit(suggestion)
        suggestAfter(suggestion)
    }

    /** Something to type with one tap that has nothing to do with what is in the field, such as a text that was just copied. */
    fun offer(text: String) {
        if (composing) return
        word = ""
        glided = ""
        suggest(listOf(text))
    }

    /** Writes the word in full, unless the cursor has moved away from it. */
    private fun complete(suggestion: String) {
        val isThere = editor.textBefore(LONGEST_WORD).takeLastWhile(::isInWord) == word
        val getsSpace = getsSpace()
        if (isThere) editor.replaceBefore(word.length, if (getsSpace) "$suggestion " else suggestion)
        dropSuggestions()
        if (isThere && getsSpace) completed = suggestion
    }

    /** Whether a space goes behind a word that is written as a whole. */
    private fun getsSpace(): Boolean {
        val next = editor.textAfter(1)
        return next.isEmpty() || next == "\n" || spacesOut && isHan(next.codePointAt(0))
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

    private fun commit(text: String) {
        val before = if (spacesOut && !bypassEngine) editor.textBefore(composed + 2).dropLast(composed) else ""
        val needsSpace = before != unspaced && needsSpace(before, text)
        editor.commitText(if (needsSpace) " $text" else text)
        if (needsSpace) spaced = "$before "
        composed = 0
        unspaced = ""
    }

    private fun deleteBackward() {
        val withLetter = if (spaced.isEmpty() || editor.hasSelection) "" else editor.textBefore(spaced.length + 1)
        if (withLetter.length <= spaced.length || !withLetter.startsWith(spaced)) return editor.deleteBackward()
        editor.replaceBefore(2, "")
        spaced = ""
    }

    private fun needsSpace(before: String, text: String): Boolean {
        if (before.isEmpty() || text.isEmpty()) return false
        val first = text.codePointAt(0)
        val last = before.codePointBefore(before.length)
        return isHan(last) && isLatin(first) || isLatin(last) && isHan(first)
    }

    private fun isHan(character: Int) = Character.UnicodeScript.of(character) == Character.UnicodeScript.HAN
    private fun isLatin(character: Int) = character < 128 && Character.isLetterOrDigit(character)

    /** Whether a word next to this one needs a space, also where that has letters such as é. */
    private fun isOfWord(character: Int) = isLatin(character) || Character.isDigit(character) || Character.UnicodeScript.of(character) == Character.UnicodeScript.LATIN

    fun pickReading(index: Int) {
        if (composing) apply(engine.pickReading(index))
    }

    /** The position that the engine has for a candidate, which has no [words] in between. */
    private fun inEngine(index: Int) = index - words.keys.count { it < index }

    fun isLearned(index: Int) = composing && index !in words && engine.isLearned(inEngine(index))

    /** Only after [isLearned]. The word stays in the list when the dictionary has it as well. */
    fun forgetCandidate(index: Int) {
        if (isLearned(index)) apply(engine.forget(inEngine(index)))
    }

    /** See [InputEngine.pinAt]. In a private field a word can only be let go. */
    fun pinAt(index: Int) =
        if (composing && index !in words) engine.pinAt(inEngine(index))?.takeIf { !isPrivate || it in pins } else null

    /** @param from behind those that were shown at first, which have all of the [words] */
    fun moreCandidates(from: Int, count: Int) = if (composing) engine.candidates(inEngine(from), count) else emptyList()

    private fun apply(output: EngineOutput) {
        if (output.commit.isNotEmpty()) {
            // Committing also replaces the composing text.
            commit(output.commit)
            composing = false
        }
        if (output.composition.isNotEmpty() || composing) {
            editor.setComposingText(output.composition)
            composing = output.composition.isNotEmpty()
            composed = output.composition.length
        }
        words = english?.among(output).orEmpty()
        val candidates = output.candidates.toMutableList()
        for ((index, word) in words) candidates.add(index, word)
        editor.showCandidates(candidates)
        editor.showReadings(output.readings)
    }

    private companion object {
        const val LONGEST_CONTEXT = 12
        const val LONGEST_WORD = 30
    }
}
