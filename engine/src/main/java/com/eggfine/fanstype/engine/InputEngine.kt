package com.eggfine.fanstype.engine

/**
 * Turns key presses into text. Modelled on librime's session API: a key goes in, and the text to commit,
 * the text being composed and the candidates come out.
 */
interface InputEngine {
    fun process(key: EngineKey): EngineOutput

    /** Picks a candidate by its position in the last [EngineOutput.candidates]. */
    fun selectCandidate(index: Int): EngineOutput

    /** Drops whatever is being composed, for example when the cursor moves to another text field. */
    fun reset()
}

sealed interface EngineKey {
    data class Character(val text: String) : EngineKey
    data object Space : EngineKey
    data object Backspace : EngineKey
    data object Enter : EngineKey
}

/**
 * @property handled false when the engine has no use for the key and the keyboard should do its usual thing with it.
 * [commit] is still valid then: an engine may finish the current word and leave the key itself to the keyboard.
 * @property composition everything being composed after this key, handled or not. Empty removes it from the text field.
 */
data class EngineOutput(
    val handled: Boolean,
    val commit: String = "",
    val composition: String = "",
    val candidates: List<String> = emptyList(),
)

/** Leaves every key to the keyboard, so letters are typed as they are. Used until librime is connected. */
object DirectEngine : InputEngine {
    private val notHandled = EngineOutput(handled = false)

    override fun process(key: EngineKey) = notHandled

    override fun selectCandidate(index: Int) = notHandled

    override fun reset() = Unit
}
