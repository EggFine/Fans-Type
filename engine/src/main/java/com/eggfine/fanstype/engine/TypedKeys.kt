package com.eggfine.fanstype.engine

/**
 * The keys with several letters that a word was typed with. What the engine shows does not tell: with fuzzy sounds it is spelled with the
 * letters of the word that was found.
 */
internal class TypedKeys {
    private var all = ""
    private var isPlain = true

    /** By their names. Empty once the user has done anything but typing letters, such as ending a syllable. */
    val keys get() = if (isPlain) all else ""

    fun add(key: EngineKey) {
        when (key) {
            is EngineKey.Letters -> all += key.letters.first()
            EngineKey.Backspace -> all = all.dropLast(1)
            else -> isPlain = false
        }
    }

    /** The user has chosen characters or a reading for a part of it. */
    fun choose() {
        isPlain = false
    }

    /** For the next word. */
    fun clear() {
        all = ""
        isPlain = true
    }
}
