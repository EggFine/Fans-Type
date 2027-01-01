package com.eggfine.fanstype.engine

import android.content.Context
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.Locale

/**
 * The words of one file that the user has imported.
 * @property id what it is kept under
 */
data class WordList(val id: String, val name: String, val count: Int)

/**
 * @property leftOut how many entries were of no use, there already in the same file, or too many
 * @property isCut whether the file was too long to be read to its end
 */
data class WordImport(val taken: Int, val leftOut: Int, val isCut: Boolean)

/**
 * Words from files of the user. librime loads them as a second dictionary: they are found in every way of typing and within
 * sentences, and are less common there than the usual words, whatever the file says. Each file is kept as a text, from
 * which the table for librime is made anew when one is added or removed, or the dictionary has changed with an update.
 * None of them counts as learned until the user has chosen it. Nothing here is for the main thread.
 */
object ImportedWords {
    /** In all files together. */
    const val MOST = 200_000
    private const val TABLE = "build/fanstype_words.table.bin" // as the schemas call it
    private const val DICTIONARY = "build/rime_ice.table.bin"
    private const val ROOM_TO_WORK = 32L shl 20
    private const val LONGEST_NAME = 60

    /** The latest first. */
    fun lists(context: Context): List<WordList> = filesIn(RimeEngine.rootIn(context)).reversed().mapNotNull { file ->
        val (name, count) = file.useLines { it.firstOrNull() }?.split('\t')?.takeIf { it.size == 2 } ?: return@mapNotNull null
        WordList(file.name, name, count.toIntOrNull() ?: 0)
    }

    /**
     * The keyboard has them once it has started the engine anew, for which [RimeEngine.open] is enough.
     * @throws WordFileException when there is nothing to take
     * @throws IOException when the file cannot be read, or there is no room
     */
    fun add(context: Context, name: String, input: InputStream): WordImport {
        val root = RimeEngine.rootIn(context).apply { mkdirs() }
        val room = MOST - lists(context).sumOf { it.count }
        if (room <= 0) throw WordFileException(WordFileProblem.FULL)
        val readings = Readings.load(context)
        val file = wordsIn(input, readings, room)
        if (root.usableSpace < ROOM_TO_WORK) throw IOException("no room for the words")
        val folder = folderIn(root)
        // The latest gets the highest
        val id = generateSequence(System.currentTimeMillis()) { it + 1 }.map { "%015d".format(Locale.ROOT, it) }.first { !File(folder, it).exists() }
        val change = {
            folder.mkdirs()
            val new = File(root, "words.new")
            new.outputStream().use { output ->
                output.bufferedWriter().apply {
                    val title = name.map { if (it.isISOControl()) ' ' else it }.joinToString("").trim().take(LONGEST_NAME)
                    append(title).append('\t').append("${file.words.size}").append('\n')
                    for (word in file.words) append(word.text).append('\t').append(word.syllables.joinToString(" ") { readings.syllables[it] }).append('\n')
                    flush()
                }
                output.fd.sync() // or a power cut could leave a part of it behind the new name
            }
            if (!new.renameTo(File(folder, id))) throw IOException("cannot rename $new")
        }
        runCatching { RimeEngine.changeWords(context, change) }.onFailure {
            File(folder, id).delete() // or it would be in the list without being of any use
            throw it
        }
        return WordImport(file.words.size, file.leftOut, file.isCut)
    }

    /** @throws IOException when it is still there */
    fun remove(context: Context, list: WordList) = RimeEngine.changeWords(context) {
        val file = File(folderIn(RimeEngine.rootIn(context)), list.id)
        if (!file.delete() && file.exists()) throw IOException("cannot delete $file")
    }

    /**
     * Writes the table for librime where there is none yet.
     * @param data the dictionary, as copied out of the app
     */
    internal fun writeTable(context: Context, root: File, data: File) {
        val files = filesIn(root)
        val table = File(data, TABLE)
        if (files.isEmpty() || table.exists()) return
        val readings = Readings.load(context)
        val syllables = File(data, DICTIONARY).inputStream().use { input -> ByteArray(40).also { input.read(it) } }.let { numberAt(it, 36) }
        // Every word would be found under the Pinyin of another
        if (syllables != readings.syllables.size) throw IOException("the readings belong to another dictionary")
        val known = HashSet<String>()
        val words = files.flatMap { file ->
            file.useLines { lines ->
                lines.drop(1).filter(known::add).mapNotNull { line ->
                    val (text, spelled) = line.split('\t').takeIf { it.size == 2 } ?: return@mapNotNull null
                    readings.syllablesOf(spelled.split(' '))?.let { SpelledWord(text, it) }
                }.toList()
            }
        }
        if (words.isEmpty()) return
        val new = File(root, "table.new")
        new.outputStream().use {
            it.write(wordTable(words, syllables))
            it.fd.sync()
        }
        if (!new.renameTo(table)) throw IOException("cannot rename $new")
    }

    /** Before a change to the files. An engine that has it open can go on with it. */
    internal fun dropTable(data: File) {
        File(data, TABLE).delete()
    }

    private fun numberAt(bytes: ByteArray, at: Int) = (0 until 4).sumOf { (bytes[at + it].toInt() and 0xff) shl 8 * it }

    private fun folderIn(root: File) = File(root, "words")

    private fun filesIn(root: File) = folderIn(root).listFiles().orEmpty().sortedBy { it.name }
}
