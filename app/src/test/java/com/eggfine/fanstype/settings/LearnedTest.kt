package com.eggfine.fanstype.settings

import com.eggfine.fanstype.engine.Phrase
import com.eggfine.fanstype.engine.Pin
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class LearnedTest {
    private val words = "# Rime user dictionary\n#@/db_name\trime_ice\n#@/db_type\tuserdb\n#@/tick\t9\nni hao \t你好\tc=2 d=1.5 t=9\n".encodeToByteArray()

    private fun zipOf(vararg files: Pair<String, ByteArray>) = ByteArrayOutputStream().also { output ->
        ZipOutputStream(output).use { zip ->
            for ((name, content) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
            }
        }
    }.toByteArray()

    @Test
    fun wordsAndPhrasesComeBack() {
        val phrases = listOf(Phrase("yx", "me@example.com"), Phrase("dz", "\"路\" 👋"))
        val file = ByteArrayOutputStream().also(Learned(words, phrases, listOf(Pin("shi shi", "史诗")))::writeTo).toByteArray()
        val learned = learnedFrom(file.inputStream())
        assertArrayEquals(words, learned.words)
        assertEquals(phrases, learned.phrases)
        assertEquals(listOf(Pin("shi shi", "史诗")), learned.pins)
        assertEquals(1, learned.wordCount)
        val onlyWords = learnedFrom(zipOf("note.txt" to words, "words.userdb.txt" to words).inputStream())
        assertEquals("from an older version", emptyList<Any>(), onlyWords.phrases + onlyWords.pins)
    }

    @Test
    fun anyOtherFileIsRefused() {
        val whole = zipOf("words.userdb.txt" to words)
        val damaged = whole.clone().also { it[60] = (it[60] + 1).toByte() }
        val others = mapOf(
            "empty" to ByteArray(0),
            "text" to words,
            "a design" to zipOf("design.json" to "{}".encodeToByteArray()),
            "other words" to zipOf("words.userdb.txt" to "ni hao\n".encodeToByteArray()),
            "cut off" to whole.copyOf(whole.size / 2),
            "damaged" to damaged,
            "far too large" to zipOf("words.userdb.txt" to words + ByteArray(20 shl 20)),
            "far too large beside the words" to zipOf("words.userdb.txt" to words, "x" to ByteArray(20 shl 20)),
        )
        for ((what, file) in others) assertThrows(what, IOException::class.java) { learnedFrom(file.inputStream()) }
    }
}
