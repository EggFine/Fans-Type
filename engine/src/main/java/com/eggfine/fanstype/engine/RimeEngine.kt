package com.eggfine.fanstype.engine

import android.content.Context
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Sounds that many speakers do not tell apart. When on, either spelling finds the words of both.
 * The order is that of kFuzzy in session.cc.
 * @property id what the choice is stored under
 */
enum class FuzzyPinyin(val id: String, val label: String) {
    RETROFLEX("zh_z", "z c s = zh ch sh"),
    N_L("n_l", "n = l"),
    F_H("f_h", "f = h"),
    R_L("r_l", "r = l"),
    AN_ANG("an_ang", "an = ang"),
    EN_ENG("en_eng", "en = eng"),
    IN_ING("in_ing", "in = ing"),
}

/**
 * What the user has chosen that the engine takes only at its start.
 * @property scheme only for [Spelling.CUSTOM]
 */
data class EngineChoices(
    val spelling: Spelling = Spelling.FULL, val fuzzy: Set<FuzzyPinyin> = emptySet(), val phrases: List<Phrase> = emptyList(),
    val scheme: DoublePinyin? = null,
)

/** Pinyin by librime with the rime-ice dictionary. */
class RimeEngine private constructor(private val handle: Long, private val choices: EngineChoices) : InputEngine {
    private var composition = ""
    private var hasCandidates = false
    private val letterKeys = choices.spelling.letterKeys
    private val hasLetterKeys = letterKeys.isNotEmpty()
    private val signs = choices.spelling.signs
    private val typed = TypedKeys()

    override fun process(key: EngineKey): EngineOutput {
        (key as? EngineKey.Character)?.let { signs?.letterFor(it.text) }?.let { return typeSign(it) }
        if (key == EngineKey.Enter && !composesText && hasCandidates) return process(EngineKey.Space)
        if ((hasLetterKeys || signs != null) && composition.isNotEmpty() && endsLetters(key)) return typeLetters(key)
        typed.add(key)
        val code = when (key) {
            // Such a key can be on any page of a design, but only one way of spelling knows it
            is EngineKey.Letters -> if (key.letters in letterKeys) key.letters.first().code else return output(handled = true)
            EngineKey.Separator -> if (composition.isEmpty()) return finishWord() else '\''.code
            is EngineKey.Character -> {
                val character = key.text.singleOrNull()?.takeIf { it in ' '..'~' } ?: return finishWord()
                if (signs != null && character.isLetter()) return finishWord() // the schema would take it for a sign
                // librime would pick a candidate by its number, but the keyboard shows no numbers beside them
                if (character.isDigit() && (composition.any(Char::isLetter) || signs != null && composition.isNotEmpty())) RimeNative.commit(handle)
                character.code // the same as in X11
            }
            is EngineKey.Symbol -> {
                // A digit goes through librime, which then knows that a point after it is a decimal point
                if (key.text.singleOrNull() in '0'..'9') return process(EngineKey.Character(key.text))
                return finishWord()
            }
            EngineKey.Space -> ' '.code
            EngineKey.Backspace -> XK_BACKSPACE
            EngineKey.Enter -> XK_RETURN
        }
        return output(handled = RimeNative.process(handle, code))
    }

    override fun endsWord(key: EngineKey) = when (key) {
        EngineKey.Space, is EngineKey.Symbol -> true
        EngineKey.Enter -> !composesText
        EngineKey.Backspace, is EngineKey.Letters -> false
        EngineKey.Separator -> RimeNative.ends(handle, '\''.code) // a quotation mark where nothing is separated
        is EngineKey.Character -> {
            val character = key.text.singleOrNull()
            if (signs != null) signs.letterFor(key.text) == null else character !in ' '..'~' || RimeNative.ends(handle, character!!.code)
        }
    }

    private fun typeSign(letter: Char): EngineOutput {
        if (letter.isDigit() && signs!!.letterFor(composition.takeLast(1)) == null) return output(handled = true) // a tone of nothing
        return output(handled = RimeNative.process(handle, letter.code))
    }

    /** Whether [key] ends the word as letters. The engine would otherwise type the names it has for these keys or the signs. */
    private fun endsLetters(key: EngineKey) = when (key) {
        is EngineKey.Letters, EngineKey.Separator, EngineKey.Backspace -> false
        EngineKey.Enter -> true
        else -> !hasCandidates && !(hasLetterKeys && key is EngineKey.Character && key.isLetter) // these can be mixed with letters
    }

    private fun typeLetters(key: EngineKey): EngineOutput {
        val isDone = key == EngineKey.Enter || key == EngineKey.Space
        if (isDone && !composesText) return output(handled = true) // nothing to take, and maybe only the last stroke is wrong
        val letters = if (composesText) composition.filterNot { it == ' ' || it == '\'' } else ""
        reset()
        if (isDone) return EngineOutput(handled = true, commit = letters)
        return process(key).let { it.copy(commit = letters + it.commit) }
    }

    override fun pickReading(index: Int): EngineOutput {
        typed.choose()
        RimeNative.pickReading(handle, index)
        return output(handled = true)
    }

    override fun selectCandidate(index: Int): EngineOutput {
        typed.choose()
        RimeNative.select(handle, index)
        return output(handled = true)
    }

    override val composesText get() = choices.spelling != Spelling.STROKE

    override fun isLearned(index: Int) = RimeNative.isLearned(handle, index)

    override fun forget(index: Int): EngineOutput {
        RimeNative.forget(handle, index)
        return output(handled = true)
    }

    override fun pinAt(index: Int) = parse(RimeNative.pinAt(handle, index)).takeIf { it.size == 2 }?.let { (pinyin, text) -> Pin(pinyin, text) }

    override fun setPins(pins: List<Pin>): EngineOutput {
        RimeNative.setPins(handle, pinBytes(pins))
        return output(handled = true)
    }

    override fun candidates(from: Int, count: Int) = parse(RimeNative.candidates(handle, from, count))

    override fun reset() {
        RimeNative.clear(handle)
        RimeNative.flush(handle)
        composition = ""
        hasCandidates = false
        typed.clear()
    }

    override fun setPrivate(isPrivate: Boolean) = RimeNative.setPrivate(handle, isPrivate)

    override fun setTraditional(isTraditional: Boolean): EngineOutput {
        RimeNative.setTraditional(handle, isTraditional)
        return output(handled = true)
    }

    private fun finishWord(): EngineOutput {
        RimeNative.commit(handle)
        return output(handled = false)
    }

    private fun output(handled: Boolean): EngineOutput {
        val parts = parse(RimeNative.output(handle, InputEngine.FIRST_CANDIDATES))
        // Keys that spell nothing are shown as the engine calls them, in upper case
        composition = if (hasLetterKeys) parts[1].lowercase() else signs?.show(parts[1]) ?: parts[1]
        val candidates = parts.drop(2)
        hasCandidates = candidates.isNotEmpty()
        val readings = if (hasLetterKeys && composition.isNotEmpty()) parse(RimeNative.readings(handle)) else emptyList()
        if (composition.isEmpty()) typed.clear()
        val nineKeys = if (hasLetterKeys) typed.keys else ""
        return EngineOutput(handled, commit = parts[0], composition, candidates, readings, nineKeys, isPinyin = Spelling.isPinyin(parts[1]))
    }

    private fun parse(bytes: ByteArray) = bytes.decodeToString().split('\u0000').dropLast(1)

    companion object {
        private const val XK_BACKSPACE = 0xff08
        private const val XK_RETURN = 0xff0d
        private const val ROOM_TO_MERGE = 16L shl 20

        private var opened: RimeEngine? = null

        /** Whether [importWords] has put words aside since the last [open]. */
        private var hasImports = false

        /** Whether [ImportedWords] are others since then. Not for [takeImports], as the keyboard may not know of it yet. */
        private var hasOtherWords = false

        /**
         * The engine of this process. Slow the first time, and slower after an update, when the dictionary is copied out
         * of the app: librime maps it into memory from a file. Not for the main thread.
         * Asking for other [choices] than before, or after [importWords] or a change to [ImportedWords], closes the previous
         * engine, which must not be used any more.
         * They are asked for only when it is this call's turn, so that a delayed one cannot bring back an old choice.
         * @throws IOException when the dictionary cannot be copied or read
         */
        @Synchronized
        fun open(context: Context, isTraditional: Boolean = false, choices: () -> EngineChoices): RimeEngine {
            val chosen = choices()
            val root = File(context.filesDir, "rime")
            val userDir = File(root, "user").apply { mkdirs() }
            opened?.let {
                if (it.choices == chosen && !hasImports && !hasOtherWords) return it
                opened = null
                RimeNative.close(it.handle)
            }
            val data = installData(context, root)
            writePhrases(userDir, chosen)
            runCatching { ImportedWords.writeTable(context, root, data) } // the usual words do without
            hasImports = false
            val fuzzy = if (chosen.spelling.hasPinyin) chosen.fuzzy else emptySet()
            hasOtherWords = false
            val handle = RimeNative.open(
                data.path, userDir.path, chosen.spelling.schema, fuzzy.fold(0) { bits, sound -> bits or (1 shl sound.ordinal) },
                chosen.scheme?.toString().orEmpty(),
            )
            if (handle == 0L) {
                data.deleteRecursively() // copied again at the next start, in case it is damaged
                throw IOException("librime cannot load the dictionary")
            }
            RimeNative.setTraditional(handle, isTraditional) // here, as it is slow the first time
            return RimeEngine(handle, chosen).also { opened = it }
        }

        /**
         * Copies the dictionary out of the app, the slow part of the first [open]. Not for the main thread.
         * @throws IOException when it cannot be copied
         */
        @Synchronized
        fun prepare(context: Context) {
            installData(context, File(context.filesDir, "rime"))
        }

        /**
         * What was learned from the user, for [importWords] on this or another phone: a text with the words and how often and
         * when each was chosen. The engine can be in use. Not for the main thread.
         * @throws IOException when the words cannot be read
         */
        @Synchronized
        fun exportWords(context: Context, choices: () -> EngineChoices): ByteArray {
            // Never closes an engine, as the keyboard may be using it
            val engine = opened ?: open(context, choices = choices)
            return RimeNative.words(engine.handle).also { if (it.isEmpty()) throw IOException("cannot read the learned words") }
        }

        /**
         * Adds [words] to those learned here once the engine is opened the next time, as nothing else may use them then.
         * Not for the main thread.
         * @throws IOException when this does not come from [exportWords], or there is no room for it
         */
        fun importWords(context: Context, words: ByteArray) {
            countWords(words)
            val root = File(context.filesDir, "rime").apply { mkdirs() }
            // Once for this file, and the rest for merging it
            if (root.usableSpace < ROOM_TO_MERGE + 8L * words.size) throw IOException("no room for the words")
            val folder = importsIn(File(root, "user")).apply { mkdirs() }
            val new = File(root, "import.new")
            try {
                new.outputStream().use {
                    it.write(words)
                    it.fd.sync() // or a power cut could leave a part of it behind the new name
                }
                // Renamed when complete. Others may be waiting there
                synchronized(this) {
                    if (!new.renameTo(File(folder, UUID.randomUUID().toString()))) throw IOException("cannot rename $new")
                    hasImports = true
                }
            } finally {
                new.delete() // still there only after a failure
            }
        }

        /**
         * Opens the engine so that it takes in what [importWords] has put aside, unless the keyboard has done so by now: that
         * one may be in use already. To be called once the keyboard has let go of the engine it had before. Not for the main thread.
         * @throws IOException as [open]
         */
        @Synchronized
        fun takeImports(context: Context, choices: () -> EngineChoices) {
            if (opened == null || hasImports) open(context, choices = choices)
        }

        internal fun rootIn(context: Context) = File(context.filesDir, "rime")

        /** Does something to the files of [ImportedWords], and has the next [open] take them as they are then. */
        @Synchronized
        internal fun changeWords(context: Context, change: () -> Unit) {
            val root = rootIn(context).apply { mkdirs() }
            val data = installData(context, root)
            hasOtherWords = true
            ImportedWords.dropTable(data) // first: without one, the next [open] makes it, whatever ends this here
            try {
                change()
            } finally {
                ImportedWords.writeTable(context, root, data) // now, as the keyboard cannot type Chinese while it waits for that
            }
        }

        /** session.cc looks here as well. */
        private fun importsIn(userDir: File) = File(userDir, "import")

        /**
         * librime reads them when it starts. Without room for a changed file there are none until the next start, as the old
         * one may have a phrase that the user has removed.
         */
        private fun writePhrases(userDir: File, choices: EngineChoices) {
            val file = File(userDir, "custom_phrase.txt")
            if (choices.phrases.isEmpty()) {
                file.delete()
                return
            }
            val table = phraseTable(choices.phrases, choices.spelling)
            if (runCatching { file.readText() }.getOrNull() == table) return
            file.delete()
            val new = File(userDir, "custom_phrase.new")
            val isWritten = runCatching { new.writeText(table) }.isSuccess && new.renameTo(file)
            if (!isWritten) new.delete()
        }

        private fun installData(context: Context, root: File): File {
            fun read(name: String) = context.assets.open("rime/$name").bufferedReader().use { it.readText().trim() }
            val target = File(root, "data-${read("version.txt")}")
            if (target.exists()) return target
            root.listFiles { file -> file.name.startsWith("data-") || file.name == "new" }?.forEach { it.deleteRecursively() }
            // Renamed when complete, so that an interrupted copy is never used
            val new = File(root, "new")
            for (name in read("files.txt").lines()) {
                val file = File(new, name)
                file.parentFile!!.mkdirs()
                context.assets.open("rime/$name").use { input -> file.outputStream().use { output ->
                    input.copyTo(output)
                    output.fd.sync() // or a power cut could leave an empty file behind the new name
                } }
            }
            if (!new.renameTo(target)) throw IOException("cannot rename $new")
            return target
        }
    }
}
