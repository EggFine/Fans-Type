package com.eggfine.fanstype.engine

/**
 * How the keys spell a syllable. In double Pinyin it takes two keys, one for its beginning and one for the rest, and
 * each scheme has its own idea of which.
 * @property id what the choice is stored under
 * @property schema the name that engine/native/data/default.custom.yaml has for it
 * @param keys what the keys stand for besides their own letters, as the spelling rules of rime-ice have it
 */
enum class Spelling(val id: String, internal val schema: String, keys: String = "") {
    FULL("full", "fanstype"),

    /** Full Pinyin, but each key has three or four letters and the engine works out which one is meant. */
    NINE_KEYS("nine", "fanstype_nine"),

    /** The same with two letters on most keys, which are where they are on the usual keyboard. */
    FOURTEEN_KEYS("fourteen", "fanstype_fourteen"),
    FLYPY(
        "flypy", "fanstype_flypy",
        "q=iu w=ei r=uan t=ue y=un u=sh i=ch o=uo p=ie s=ong,iong d=ai f=en g=eng h=ang j=an k=ing,uai l=iang,uang " +
            "z=ou x=ia,ua c=ao v=zh,ui b=in n=iao m=ian",
    ),
    ZIRANMA(
        "ziranma", "fanstype_ziranma",
        "q=iu w=ia,ua r=uan t=ue y=ing,uai u=sh i=ch o=uo p=un s=ong,iong d=iang,uang f=en g=eng h=ang j=an k=ao l=ai " +
            "z=ei x=ie c=iao v=zh,ui b=ou n=in m=ian",
    ),
    MSPY(
        "mspy", "fanstype_mspy",
        "q=iu w=ia,ua r=uan t=ue y=uai,ü u=sh i=ch o=uo p=un s=ong,iong d=iang,uang f=en g=eng h=ang j=an k=ao l=ai ;=ing " +
            "z=ei x=ie c=iao v=zh,ui b=ou n=in m=ian",
    ),
    SOGOU(
        "sogou", "fanstype_sogou",
        "q=iu w=ia,ua r=uan t=ue y=uai,ü u=sh i=ch o=uo p=un s=ong,iong d=iang,uang f=en g=eng h=ang j=an k=ao l=ai ;=ing " +
            "z=ei x=ie c=iao v=zh,ui b=ou n=in m=ian",
    ),
    ABC(
        "abc", "fanstype_abc",
        "q=ei w=ian e=ch r=iu t=iang,uang y=ing o=uo p=uan a=zh s=ong,iong d=ia,ua f=en g=eng h=ang j=an k=ao l=ai " +
            "z=iao x=ie c=in,uai v=sh b=ou n=un m=ue,ui",
    ),
    ZIGUANG(
        "ziguang", "fanstype_ziguang",
        "q=ao w=en r=an t=eng y=in,uai u=zh i=sh o=uo p=ai a=ch s=ang d=ie f=ian g=iang,uang h=ong,iong j=iu k=ei l=uan ;=ing " +
            "z=ou x=ia,ua b=iao n=ue,ui m=un",
    ),
    JIAJIA(
        "jiajia", "fanstype_jiajia",
        "q=ing w=ei r=en t=eng y=ong,iong u=ch i=sh o=uo p=ou s=ai d=ao f=an g=ang h=iang,uang j=ian k=iao l=in " +
            "z=un x=uai,ue c=uan v=zh,ui b=ia,ua n=iu m=ie",
    ),

    /** Double Pinyin where the keys stand for what the user wants, see [DoublePinyin]. */
    CUSTOM("custom", "fanstype_custom");

    /** What a key stands for besides its own letter, at most two sounds. */
    val sounds: Map<String, List<String>> =
        keys.split(' ').filter { it.isNotEmpty() }.associate { it.substringBefore('=') to it.substringAfter('=').split(',') }

    /** Whether a syllable may end with a semicolon, which the usual letters do not have. */
    val needsSemicolon get() = SEMICOLON in sounds

    /** What is on each of the keys with several letters, or nothing when every letter has its own. */
    val letterKeys: List<String> get() = when (this) {
        NINE_KEYS -> NINE
        FOURTEEN_KEYS -> FOURTEEN
        else -> emptyList()
    }

    /** The [letters] of a word as the engine knows the keys that it is typed with. */
    internal fun keysFor(letters: String) =
        letters.map { letter -> letterKeys.find { letter.uppercaseChar() in it }?.first() ?: letter }.joinToString("")

    companion object {
        const val SEMICOLON = ";"

        /** The letters on nine keys. A key is known to the engine by its first letter. */
        val NINE = listOf("ABC", "DEF", "GHI", "JKL", "MNO", "PQRS", "TUV", "WXYZ")

        /** The same on fourteen keys. */
        val FOURTEEN = listOf("QW", "ER", "TY", "UI", "OP", "AS", "DF", "GH", "JK", "L", "ZX", "CV", "BN", "M")

        /** Whether what the engine shows for such keys is nothing but whole syllables, without names of keys that are left over. */
        internal fun isPinyin(shown: String) = shown.split(' ').all { part -> part.none(Char::isUpperCase) && part.any { it in "aeiouv" } }
    }
}
