package com.eggfine.fanstype.settings

import com.eggfine.fanstype.design.readAtMost
import com.eggfine.fanstype.engine.Phrase
import com.eggfine.fanstype.engine.Pin
import com.eggfine.fanstype.engine.countWords
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** What the user has taught the keyboard: the [words] as the engine writes them, the phrases, and the words that come first. */
internal class Learned(val words: ByteArray, val phrases: List<Phrase>, val pins: List<Pin> = emptyList()) {
    val wordCount = countWords(words)

    fun writeTo(output: OutputStream) = ZipOutputStream(output).use { zip ->
        for ((name, content) in listOf(WORDS to words, PHRASES to phrases.toJson().encodeToByteArray(), PINS to pins.toJson().encodeToByteArray())) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(content)
        }
    }
}

// The names in the zip file
private const val WORDS = "words.userdb.txt"
private const val PHRASES = "phrases.json"
private const val PINS = "pins.json"
private const val MOST_ENTRIES = 10
private const val MOST_BYTES = 16 shl 20

/** @throws IOException when the file cannot be read, is damaged, or has no words in it */
internal fun learnedFrom(input: InputStream): Learned = try {
    val zip = ZipInputStream(input.buffered())
    var words: ByteArray? = null
    var phrases = emptyList<Phrase>()
    var pins = emptyList<Pin>()
    // The sizes in the file may be wrong, and what is not known here has to be read as well to get past it
    for (entry in generateSequence { zip.nextEntry }.take(MOST_ENTRIES)) {
        val content = zip.readAtMost(MOST_BYTES)
        when (entry.name) {
            WORDS -> words = content
            PHRASES -> phrases = phrasesOf(content.decodeToString())
            PINS -> pins = pinsOf(content.decodeToString())
        }
    }
    Learned(words ?: throw IOException("no words in the file"), phrases, pins)
} catch (e: IllegalArgumentException) { // a strange name in the zip file
    throw IOException(e)
}
