package com.eggfine.fanstype.engine

/**
 * A scheme of double Pinyin that the user has made: for each of the [SOUNDS] the key that stands for it. The sounds of one
 * letter are on their own keys. double_pinyin.cc reads it as well, and types by it.
 * @property zero the first key of a syllable that begins with a vowel, or nothing when that is its first letter: ah for ang
 */
data class DoublePinyin(val keys: Map<String, String>, val zero: String = "") {
    /** What each key stands for besides its own letter, as [Spelling.sounds] has it: in two parts at most, and without ü on the V. */
    val sounds: Map<String, List<String>> by lazy {
        val all = SOUNDS.filter { (it != ER || zero.isNotEmpty()) && (it != "ü" || keys[it] != "v") }.groupBy { keys.getValue(it) }
        all.mapValues { (_, sounds) -> if (sounds.size <= 2) sounds else sounds.chunked((sounds.size + 1) / 2).map { it.joinToString(" ") } }
    }

    val needsSemicolon get() = Spelling.SEMICOLON in keys.values

    /** The syllables that are typed with the same keys as another one, by these keys. Both are offered then. */
    val conflicts: Map<String, List<String>> by lazy {
        SYLLABLES.groupBy(::keysFor).filterValues { it.size > 1 }
    }

    /** The sounds that have to go to other keys to end the [conflicts]: with zh and b on the same key that is zh, whatever follows. */
    val conflictingSounds: Set<String> by lazy {
        conflicts.values.flatMapTo(mutableSetOf()) { syllables ->
            val (initials, rests) = syllables.map(::partsOf).unzip()
            when {
                initials.distinct().size == 1 -> rests.filter { it in keys }
                zero.isNotEmpty() && "" in initials -> initials.filter { it in keys } + ZERO
                else -> initials.filter { it in keys }
            }
        }
    }

    private fun keysFor(syllable: String): String {
        val (initial, rest) = partsOf(syllable)
        val key = keys[rest] ?: rest
        return when {
            initial.isNotEmpty() -> (keys[initial] ?: initial) + key
            zero.isNotEmpty() -> zero + key
            rest.length == 2 -> rest
            else -> rest.take(1) + key
        }
    }

    fun with(sound: String, key: String) = if (sound == ZERO) copy(zero = key) else copy(keys = keys + (sound to key))

    /** For [parse] and for the engine. */
    override fun toString() = SOUNDS.joinToString(" ") { "$it=${keys[it]}" } + if (zero.isEmpty()) "" else " $ZERO=$zero"

    companion object {
        val INITIALS = listOf("zh", "ch", "sh")

        /** Only where [zero] is a key: otherwise it is typed as it is written. */
        const val ER = "er"
        const val ZERO = "zero"
        val FINALS = listOf(
            "ai", "ei", "ao", "ou", "an", "en", "ang", "eng", "ong", "ia", "ie", "iao", "iu", "ian", "in", "iang", "ing", "iong",
            "ua", "uo", "uai", "ui", "uan", "un", "uang", "ue", "ü", ER,
        )
        val SOUNDS = INITIALS + FINALS

        /** What can be [zero]: a letter that no syllable begins with, or that of a vowel. */
        val VOWELS = listOf("o", "a", "e", "i", "u", "v")

        /** What can begin a syllable, and what can be its second key. */
        private val LETTERS = ('a'..'z').map { it.toString() }

        /** The syllables of Mandarin by what they begin with. lo is left out, which every scheme types like luo. */
        private val SYLLABLES = """
            - a ai an ang ao e ei en eng er o ou
            b a ai an ang ao ei en eng i ian iao ie in ing o u
            p a ai an ang ao ei en eng i ian iao ie in ing o ou u
            m a ai an ang ao e ei en eng i ian iao ie in ing iu o ou u
            f a an ang ei en eng o ou u
            d a ai an ang ao e ei en eng i ia ian iao ie ing iu ong ou u uan ui un uo
            t a ai an ang ao e ei eng i ian iao ie ing ong ou u uan ui un uo
            n a ai an ang ao e ei en eng i ian iang iao ie in ing iu ong ou u uan uo ue ü
            l a ai an ang ao e ei eng i ia ian iang iao ie in ing iu ong ou u uan ue un uo ü
            g a ai an ang ao e ei en eng ong ou u ua uai uan uang ui un uo
            k a ai an ang ao e ei en eng ong ou u ua uai uan uang ui un uo
            h a ai an ang ao e ei en eng ong ou u ua uai uan uang ui un uo
            j i ia ian iang iao ie in ing iong iu u uan ue un
            q i ia ian iang iao ie in ing iong iu u uan ue un
            x i ia ian iang iao ie in ing iong iu u uan ue un
            zh a ai an ang ao e ei en eng i ong ou u ua uai uan uang ui un uo
            ch a ai an ang ao e en eng i ong ou u ua uai uan uang ui un uo
            sh a ai an ang ao e ei en eng i ou u ua uai uan uang ui un uo
            r an ang ao e en eng i ong ou u ua uan ui un uo
            z a ai an ang ao e ei en eng i ong ou u uan ui un uo
            c a ai an ang ao e en eng i ong ou u uan ui un uo
            s a ai an ang ao e en eng i ong ou u uan ui un uo
            y a an ang ao e i in ing o ong ou u uan ue un
            w a ai an ang ei en eng o u
        """.trimIndent().lines().flatMap { line ->
            val (initial, finals) = line.split(' ', limit = 2)
            finals.split(' ').map { (if (initial == "-") "" else initial) + it }
        }

        private fun partsOf(syllable: String) = syllable.indexOfFirst { it in "aeiouü" }.let { syllable.take(it) to syllable.drop(it) }

        /** The schemes that come with the app, to begin with. */
        val BUILT_IN = mapOf(
            Spelling.FLYPY to of(Spelling.FLYPY, "r", ""), Spelling.ZIRANMA to of(Spelling.ZIRANMA, "r", ""),
            Spelling.MSPY to of(Spelling.MSPY, "r", "o"), Spelling.SOGOU to of(Spelling.SOGOU, "r", "o"), Spelling.ABC to of(Spelling.ABC, "r", "o"),
            Spelling.ZIGUANG to of(Spelling.ZIGUANG, "j", "o"), Spelling.JIAJIA to of(Spelling.JIAJIA, "q", "o"),
        )

        /** @param er where the scheme has it, which its keys do not show */
        private fun of(scheme: Spelling, er: String, zero: String): DoublePinyin {
            val keys = scheme.sounds.flatMap { (key, sounds) -> sounds.map { it to key } }.toMap()
            return DoublePinyin(mapOf("ü" to "v", ER to er) + keys, zero)
        }

        /** The semicolon cannot begin a syllable, as it is punctuation behind one. */
        fun canBeOn(sound: String, key: String) = key in LETTERS || key == Spelling.SEMICOLON && sound in FINALS

        /** Null when a sound has no key, or one that cannot be typed there. */
        fun parse(text: String): DoublePinyin? {
            val keys = text.split(' ').filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
            val zero = keys[ZERO].orEmpty()
            val isWhole = SOUNDS.all { canBeOn(it, keys[it].orEmpty()) }
            return if (isWhole && (zero.isEmpty() || zero in LETTERS)) DoublePinyin(SOUNDS.associateWith(keys::getValue), zero) else null
        }
    }
}
