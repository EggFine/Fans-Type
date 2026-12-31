package com.eggfine.fanstype.engine

/**
 * A word that the user has fixed to the first place for what they had typed.
 * @property pinyin that, the same with every [Spelling]: syllables such as "shi shi", or only their first letters
 * @property text the word as it was shown, maybe in traditional characters
 */
data class Pin(val pinyin: String, val text: String)

/** The pins as session.cc takes them: both parts of each with a zero byte behind it. */
internal fun pinBytes(pins: List<Pin>) = pins.joinToString("") { "${it.pinyin}\u0000${it.text}\u0000" }.encodeToByteArray()
