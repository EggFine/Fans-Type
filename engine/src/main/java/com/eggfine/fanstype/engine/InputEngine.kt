package com.eggfine.fanstype.engine

/**
 * Turns key presses into text. Modelled on librime's session API: a key goes in, and the text to commit,
 * the text being composed and the candidates come out.
 */
interface InputEngine {
    fun process(key: EngineKey): EngineOutput

    /** Whether this key would take the first candidate, if there is one, rather than going on with the word or doing something to it. */
    fun endsWord(key: EngineKey) = false

    /** Whether what is being composed could be meant as it is, like letters. Unfinished strokes are nothing. */
    val composesText get() = true

    /** Picks a candidate by its position in the last [EngineOutput.candidates]. */
    fun selectCandidate(index: Int): EngineOutput

    /** Settles for one of [EngineOutput.readings] by its position. */
    fun pickReading(index: Int): EngineOutput

    /** Whether this candidate is there, or this far in front, because it was chosen before. */
    fun isLearned(index: Int): Boolean

    /** Drops what was learned about a candidate, until it is chosen again. */
    fun forget(index: Int): EngineOutput

    /** How this candidate is fixed to the first place, or would be. Null when it is no word, such as an emoji or a date. */
    fun pinAt(index: Int): Pin?

    /** The words that come first for what is typed for them, whatever was learned. The first one wins. */
    fun setPins(pins: List<Pin>): EngineOutput

    /** Candidates beyond those in the last output, for scrolling. Empty at the end of the list. */
    fun candidates(from: Int, count: Int): List<String>

    /** Drops whatever is being composed, for example when the cursor moves to another text field. */
    fun reset()

    /** While private, nothing that is typed may be learned. */
    fun setPrivate(isPrivate: Boolean)

    /** Whether candidates come in traditional characters. Words are learned in simplified ones either way. */
    fun setTraditional(isTraditional: Boolean): EngineOutput

    companion object {
        /** How many candidates an [EngineOutput] holds at most. */
        const val FIRST_CANDIDATES = 24
    }
}

sealed interface EngineKey {
    data class Character(val text: String) : EngineKey {
        /** One that spells Pinyin. */
        val isLetter get() = text.singleOrNull() in 'a'..'z'
    }

    /** One of [Spelling.letterKeys]. */
    data class Letters(val letters: String) : EngineKey

    /** Ends a syllable where the engine might not. */
    data object Separator : EngineKey

    /** Finishes the word and is then typed exactly as it is, unlike a [Character], which the engine may translate. */
    data class Symbol(val text: String) : EngineKey
    data object Space : EngineKey
    data object Backspace : EngineKey
    data object Enter : EngineKey
}

/**
 * @property handled false when the engine has no use for the key and the keyboard should do its usual thing with it.
 * [commit] is still valid then: an engine may finish the current word and leave the key itself to the keyboard.
 * @property composition everything being composed after this key, handled or not. Empty removes it from the text field.
 * @property readings what the next keys may spell, the likely ones first. Only for [Spelling.letterKeys].
 * @property nineKeys the keys that are being composed, by their names, while they may be a word of another language as well:
 * the user has not chosen anything for a part of them yet. Only for [Spelling.letterKeys], nine or fourteen.
 * @property isPinyin whether the first candidate has a whole syllable for all of the [nineKeys]. Otherwise it is not likely what is meant.
 */
data class EngineOutput(
    val handled: Boolean,
    val commit: String = "",
    val composition: String = "",
    val candidates: List<String> = emptyList(),
    val readings: List<String> = emptyList(),
    val nineKeys: String = "",
    val isPinyin: Boolean = true,
)

/** Leaves every key to the keyboard, so letters are typed as they are. Used until librime has started. */
object DirectEngine : InputEngine {
    private val notHandled = EngineOutput(handled = false)

    override fun process(key: EngineKey) = notHandled

    override fun selectCandidate(index: Int) = notHandled

    override fun pickReading(index: Int) = notHandled

    override fun isLearned(index: Int) = false

    override fun forget(index: Int) = notHandled

    override fun pinAt(index: Int): Pin? = null

    override fun setPins(pins: List<Pin>) = notHandled

    override fun candidates(from: Int, count: Int) = emptyList<String>()

    override fun reset() = Unit

    override fun setPrivate(isPrivate: Boolean) = Unit

    override fun setTraditional(isTraditional: Boolean) = notHandled
}
