package com.eggfine.fanstype.engine

/** Signs that are typed in the place of letters, each with the letter that the schema has for it. */
internal class Signs(private val signs: String, private val letters: String) {
    fun letterFor(text: String) = text.singleOrNull()?.let(signs::indexOf)?.let(letters::getOrNull)

    /** A digit in the schema. It belongs to the syllable in front of it. */
    fun isTone(sign: Char) = letterFor(sign.toString())?.isDigit() == true

    /** What the engine shows, with the letters that it could not make anything of as signs. */
    fun show(composition: String) =
        if (composition.none(Char::isLetter)) composition else composition.map { signs.getOrNull(letters.indexOf(it)) ?: it }.joinToString("")

    companion object {
        val STROKES = Signs("一丨丿丶乛＊", "hspnzx")
        val ZHUYIN = Signs("ㄅㄆㄇㄈㄉㄊㄋㄌㄍㄎㄏㄐㄑㄒㄓㄔㄕㄖㄗㄘㄙㄧㄨㄩㄚㄛㄜㄝㄞㄟㄠㄡㄢㄣㄤㄥㄦˊˇˋ˙", "bpmfdtnlgkhjqxZCSrzcsiuvaoeEAIOUMNKGR2345")
    }
}

/** Null where letters are typed. */
internal val Spelling.signs
    get() = when (this) {
        Spelling.STROKE -> Signs.STROKES
        Spelling.ZHUYIN -> Signs.ZHUYIN
        else -> null
    }
