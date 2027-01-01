package com.eggfine.fanstype.engine

import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.DataFormatException
import java.util.zip.Inflater

/**
 * Reads the dictionaries that Sogou (.scel), QQ (.qcel, which is the same, and .qpyd before that) and Baidu (.bdict) offer
 * for download. Their formats are not documented: this is what the files have in common. A damaged one is read up to where
 * it makes no sense.
 * @param onWord gets each word with its Pinyin, or without any where the file has none that fits
 * @return how many more words there are, by what the file says itself, or null when it is none of these formats
 */
internal fun sharedWordsIn(bytes: ByteArray, size: Int, onWord: (String, List<String>) -> Unit): Int? {
    val file = ByteBuffer.wrap(bytes, 0, size).order(ByteOrder.LITTLE_ENDIAN)
    val (counts, read) = when {
        file.startsWith(SOGOU) -> listOf(SOGOU_COUNT) to ::readSogou
        file.startsWith(BAIDU) -> listOf(BAIDU_COUNT, BAIDU_MIXED_COUNT) to ::readBaidu
        file.isOldQQ() -> listOf(OLD_QQ_COUNT) to ::readOldQQ
        else -> return null
    }
    var words = 0
    try {
        read(file) { text, spelled ->
            words++
            onWord(text, spelled)
        }
    } catch (_: BufferUnderflowException) {
        // It ends too early
    } catch (_: IllegalArgumentException) {
        // It names a place behind its end
    }
    return if (size < counts.max() + 4) 0 else (counts.sumOf { file.getInt(it).toLong() } - words).coerceIn(0, size.toLong()).toInt()
}

private val SOGOU = byteArrayOf(0x40, 0x15, 0, 0)
private const val SOGOU_GROUPS = 0x120
private const val SOGOU_COUNT = 0x124
private const val SOGOU_SYLLABLES = 0x1540
private const val LONGEST_SYLLABLE = 6

/** A list of syllables with their numbers, and behind it the words: those with the same Pinyin are together. */
private fun readSogou(file: ByteBuffer, onWord: (String, List<String>) -> Unit) {
    file.position(SOGOU_GROUPS)
    val groups = file.int
    file.position(SOGOU_SYLLABLES)
    val count = file.int
    val syllables = HashMap<Int, String>()
    // Nobody writes longer ones, which would be looked up for every word again
    repeat(count) { syllables[file.number()] = file.text(file.number()).takeIf { it.length <= LONGEST_SYLLABLE }.orEmpty() }
    repeat(groups) {
        val words = file.number()
        val spelled = List(file.number() / 2) { syllables[file.number()].orEmpty() }
        repeat(words) {
            val text = file.text(file.number())
            file.text(file.number()) // the place it had in the list of its author
            onWord(text, spelled)
        }
    }
}

private val BAIDU = "biptbdsw".toByteArray()
private const val BAIDU_WORDS = 0x40
private const val BAIDU_COUNT = 0x70
private const val BAIDU_MIXED = 0x60
private const val BAIDU_MIXED_COUNT = 0x78

// By their numbers in the file
private val INITIALS = "c d b f g h ch j k l m n  p q r s t sh zh w x y z".split(' ')
private val FINALS = "uang iang iong ang eng ian iao ing ong uai uan ai an ao ei en er ua ie in iu ou ia ue ui un uo a e i o u v".split(' ')

/** Each word has two bytes of Pinyin for each of its characters. Those with letters in them, such as 三里屯SOHO, are in a part of their own. */
private fun readBaidu(file: ByteBuffer, onWord: (String, List<String>) -> Unit) {
    file.readPart(BAIDU_WORDS) {
        val characters = file.number()
        file.number() // always 0
        val spelled = List(characters) { INITIALS.getOrElse(file.get().toInt()) { "" } + FINALS.getOrElse(file.get().toInt()) { "" } }
        onWord(file.text(2 * characters), spelled)
    }
    file.readPart(BAIDU_MIXED) {
        // How it is typed comes first, either like sanlitunsoho or like san'li'tun'SOHO
        val joined = file.number()
        file.number() // always 0
        val parted = file.number()
        val characters = file.number()
        file.text(2 * (joined + parted))
        onWord(file.text(2 * characters), emptyList())
    }
}

private const val OLD_QQ_WORDS = 0x38
private const val OLD_QQ_PACKED = 0x3c
private const val OLD_QQ_UNPACKED = 0x40
private const val OLD_QQ_COUNT = 0x44
private const val OLD_QQ_HEAD = 0x48
private const val OLD_QQ_ENTRY = 10

/** It may have no mark of its own: its numbers have to fit together, and the words to be packed as in a zip file. */
private fun ByteBuffer.isOldQQ(): Boolean {
    if (limit() < OLD_QQ_HEAD) return false
    val start = getInt(OLD_QQ_WORDS)
    val count = getInt(OLD_QQ_COUNT)
    return start in OLD_QQ_HEAD..limit() - 2 && getInt(OLD_QQ_PACKED) > 0 && getShort(start).toInt() and 0x0f == 8 &&
        ((get(start).toInt() and 0xff) * 256 + (get(start + 1).toInt() and 0xff)) % 31 == 0 &&
        count > 0 && getInt(OLD_QQ_UNPACKED) / OLD_QQ_ENTRY >= count
}

/** First an entry for each word: how long its Pinyin is, how long the word is, and where the two are. */
private fun readOldQQ(file: ByteBuffer, onWord: (String, List<String>) -> Unit) {
    val count = file.getInt(OLD_QQ_COUNT)
    val words = file.unpacked(file.getInt(OLD_QQ_WORDS), file.getInt(OLD_QQ_UNPACKED))
    repeat(count) { index ->
        words.position(index * OLD_QQ_ENTRY)
        val spelled = words.get().toInt() and 0xff
        val length = words.get().toInt() and 0xff
        words.int // for a few words something else than 0
        words.position(words.int)
        val pinyin = String(ByteArray(spelled).also(words::get), Charsets.US_ASCII)
        onWord(words.text(length), pinyin.split('\''))
    }
}

/** @param size what the file says. What is left of a damaged one is read as well. */
private fun ByteBuffer.unpacked(start: Int, size: Int): ByteBuffer {
    val inflater = Inflater()
    val bytes = ByteArray(minOf(size, MOST_UNPACKED))
    var length = 0
    try {
        inflater.setInput(array(), start, limit() - start)
        // In small parts, as the one in which it finds the damage is lost
        while (length < bytes.size) length += inflater.inflate(bytes, length, minOf(1024, bytes.size - length)).also { if (it == 0) break }
    } catch (_: DataFormatException) {
        // Up to there
    } finally {
        inflater.end()
    }
    return ByteBuffer.wrap(bytes, 0, length).order(ByteOrder.LITTLE_ENDIAN)
}

private const val MOST_UNPACKED = 40 shl 20 // about a million words

/** @param at where the file says where the part begins, and how long it is */
private fun ByteBuffer.readPart(at: Int, readWord: () -> Unit) {
    position(at)
    val start = int
    val length = int
    position(start)
    while (position() - start < length) readWord()
}

private fun ByteBuffer.startsWith(mark: ByteArray) = limit() >= mark.size && mark.indices.all { get(it) == mark[it] }

private fun ByteBuffer.number() = short.toInt() and 0xffff

private fun ByteBuffer.text(length: Int) = String(ByteArray(length).also(::get), Charsets.UTF_16LE)
