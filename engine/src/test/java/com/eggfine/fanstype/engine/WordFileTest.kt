package com.eggfine.fanstype.engine

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.util.zip.DeflaterOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private val READINGS = """
    K
    guo	国國
    hang	航
    ka	卡
    la	拉
    lv	旅绿
    na	娜
    ning	宁
    fu	芙
    o
    xing	行星
    yin	银
    yuan	原
    shen	神
    zhong	中重
    chong	虫

    银行	yin hang
    重重	chong chong
""".trimIndent()

internal fun readings() = Readings(READINGS.lineSequence())

class WordFileTest {
    private val readings = readings()

    private fun read(bytes: ByteArray, room: Int = 1000) = wordsIn(bytes.inputStream(), readings, room)

    private fun read(text: String, charset: Charset = Charsets.UTF_8, room: Int = 1000) = read(text.toByteArray(charset), room)

    private fun WordFile.spelled() = words.map { word -> word.text + " " + word.syllables.joinToString(" ") { readings.syllables[it] } }

    private fun assertRead(expected: String, line: String) = assertEquals(line, listOf(expected), read(line).spelled())

    private fun problemOf(bytes: ByteArray, room: Int = 1000) = assertThrows(WordFileException::class.java) { read(bytes, room) }.problem

    @Test
    fun `a word may stand alone or beside its Pinyin, in any order`() {
        for (line in listOf(
            "芙宁娜", "芙宁娜 fu ning na", "'fu'ning'na 芙宁娜", "fu'ning'na 芙宁娜 120", "芙宁娜\tfu ning na\t120", "芙宁娜\t120\tfu ning na", "芙宁娜,fu'ning'na,1",
            "  芙宁娜　fú níng nà ", "芙宁娜 fu2 ning2 na4", "FU NING NA 芙宁娜", "芙宁娜 funingna", "芙宁娜\tfu'ning'na'\t3",
        )) assertRead("芙宁娜 fu ning na", line)
    }

    @Test
    fun `its own Pinyin counts when it fits, and a guess when not`() {
        assertRead("重行 chong hang", "重行 chong hang")
        assertRead("重行 zhong xing", "重行 khlg")
        assertRead("重行 zhong xing", "重行 chong")
        assertRead("绿卡 lv ka", "绿卡 lǜ kǎ")
        assertRead("绿卡 lv ka", "绿卡 lu:4 ka3")
    }

    @Test
    fun `characters are read as in the words that are known`() {
        assertRead("中国银行 zhong guo yin hang", "中国银行")
        assertRead("重重 chong chong", "重重")
        assertRead("国重 guo zhong", "国重")
        assertRead("芙·宁娜 fu ning na", "芙·宁娜")
        assertRead("K拉 K la", "K拉")
    }

    @Test
    fun `several words in a line are as many words`() {
        assertEquals(listOf("原神 yuan shen", "星国 xing guo"), read("原神 星国").spelled())
        assertEquals(1, read("原神 星国 yuan shen\n原神").leftOut) // whose Pinyin is it
    }

    @Test
    fun `the frequent ones come first and the others stay in order`() {
        assertEquals(listOf("中国", "原神", "银行", "国航"), read("银行\n国航\n原神 7\n中国 zhong guo 90.5").words.map { it.text })
    }

    @Test
    fun `what is no word is left out and counted`() {
        val file = read("# 注释\n\n原神\n原神\n神\nhello\n原神123\n龘龘\n原神，银行。\n${"国".repeat(21)}\n2024\n")
        assertEquals(listOf("原神 yuan shen", "银行 yin hang"), file.spelled())
        assertEquals(8, file.leftOut)
        assertFalse(file.isCut)
    }

    @Test
    fun `a dictionary of Rime begins behind its header`() {
        val file = read(
            "# Rime dictionary\n# encoding: utf-8\n\n---\nname: 原神\nversion: \"1\"\nsort: by_weight\ncolumns:\n  - text\n...\n\n# 人物\n" +
                "芙宁娜\tfu ning na\t100\n原神\tyuan shen\t200\n银行\n",
        )
        assertEquals(listOf("原神 yuan shen", "芙宁娜 fu ning na", "银行 yin hang"), file.spelled())
        assertEquals(0, file.leftOut)
        assertEquals(WordFileProblem.NO_WORDS, problemOf("---\nname: 原神\n原神\n".toByteArray()))
    }

    @Test
    fun `every usual encoding and line end is understood`() {
        val text = "芙宁娜 fu ning na\r\n原神\r\n"
        val expected = listOf("芙宁娜 fu ning na", "原神 yuan shen")
        for (name in listOf("UTF-8", "UTF-16LE", "UTF-16BE", "GB18030", "GBK")) {
            assertEquals(name, expected, read(text, Charset.forName(name)).spelled())
            if (name.startsWith("UTF")) assertEquals("$name with a mark", expected, read("\uFEFF$text", Charset.forName(name)).spelled())
        }
        assertEquals(expected, read(text.replace("\r\n", "\r")).spelled())
        assertEquals(listOf("原神 yuan shen"), read("原神 yuan shen", Charsets.UTF_16BE).spelled())
    }

    @Test
    fun `a list in Big5 is not taken for another encoding`() {
        val words = listOf("中國", "銀行", "臺灣", "電腦", "軟體", "網路", "學習", "時間", "問題", "開發", "資料", "圖書館", "經濟", "歷史", "藝術")
        val all = Readings((listOf("o\t" + words.joinToString("")) + "").asSequence())
        fun textsIn(charset: String) = wordsIn(words.joinToString("\n").toByteArray(Charset.forName(charset)).inputStream(), all, 100).words.map { it.text }
        for (charset in listOf("Big5", "GB18030", "UTF-8")) assertEquals(charset, words, textsIn(charset))
    }

    @Test
    fun `Japanese in its old encoding is refused`() {
        val japanese = "ひらがなとカタカナのじしょ、日本語の単語を並べたファイルです\n".repeat(5)
        assertEquals(WordFileProblem.NO_TEXT, problemOf(japanese.toByteArray(Charset.forName("Shift_JIS"))))
    }

    @Test
    fun `everything may be in one line`() {
        val file = read("芙宁娜 原神、".repeat(700_000)) // nearly 20 MB
        assertEquals(listOf("芙宁娜", "原神"), file.words.map { it.text })
        assertEquals(1_399_998, file.leftOut)
        assertEquals(WordFileProblem.NO_WORDS, problemOf("国".repeat(100_000).toByteArray()))
    }

    @Test
    fun `a damaged character costs only its own line`() {
        val good = "芙宁娜\n".repeat(30).toByteArray()
        val file = read(good + byteArrayOf(0xe5.toByte(), 0x8e.toByte(), '\n'.code.toByte()) + "原神\n".toByteArray())
        assertEquals(listOf("芙宁娜 fu ning na", "原神 yuan shen"), file.spelled())
    }

    /** As far as such files have been understood: the words begin right behind the syllables, wherever that is. */
    private fun sogou(kind: Int, vararg groups: Pair<String, List<String>>, syllables: List<String> = listOf("hang", "xing", "yin", "chong", "K", "la")) = bytes {
        put(byteArrayOf(0x40, 0x15, 0, 0, kind.toByte(), 0x43, 0x53, 1))
        putInt(0x120, groups.size).putInt(0x124, groups.sumOf { it.second.size })
        position(0x1540)
        putInt(syllables.size)
        fun text(text: String) = text.toByteArray(Charsets.UTF_16LE).let { putShort(it.size.toShort()).put(it) }
        for ((number, syllable) in syllables.withIndex()) putShort(number.toShort()).also { text(syllable) }
        for ((spelled, words) in groups) {
            val numbers = spelled.split(' ').map(syllables::indexOf)
            putShort(words.size.toShort()).putShort((2 * numbers.size).toShort())
            for (number in numbers) putShort(number.toShort())
            for (word in words) text(word).putShort(10).put(ByteArray(10) { 7 })
        }
        put(ByteArray(20) { 0x21 }) // some have more behind the words
    }

    private fun baidu(vararg words: Pair<String, List<Int>>, mixed: List<String> = emptyList()) = bytes {
        put("biptbdsw".toByteArray()).putInt(0x40, 0x350).putInt(0x44, words.sumOf { 4 + 4 * it.first.length }).putInt(0x70, words.size).putInt(0x78, mixed.size)
        position(0x350)
        for ((text, spelled) in words) {
            putShort(text.length.toShort()).putShort(0)
            for (number in spelled) put(number.toByte())
            put(text.toByteArray(Charsets.UTF_16LE))
        }
        putInt(0x60, position()).putInt(0x64, mixed.sumOf { 18 + 2 * it.length })
        for ((index, text) in mixed.withIndex()) {
            putShort(if (index % 2 == 0) 5 else 0).putShort(0).putShort(if (index % 2 == 0) 0 else 5)
            putShort(text.length.toShort()).put("abcde$text".toByteArray(Charsets.UTF_16LE))
        }
        put(ByteArray(20) { 0x21 })
    }

    /** @param size what the file says about that */
    private fun oldQQ(vararg words: Pair<String, String>, count: Int = words.size, size: Int? = null, more: ByteArray = ByteArray(0)): ByteArray {
        val unpacked = bytes {
            var at = 10 * words.size
            for ((text, pinyin) in words) {
                put(pinyin.length.toByte()).put((2 * text.length).toByte()).putInt(if (text.length == 2) 0 else 0x42c80000).putInt(at)
                at += pinyin.length + 2 * text.length
            }
            for ((text, pinyin) in words) put(pinyin.toByteArray()).put(text.toByteArray(Charsets.UTF_16LE))
        } + more
        val packed = ByteArrayOutputStream().also { out -> DeflaterOutputStream(out).use { it.write(unpacked) } }.toByteArray()
        return bytes {
            put(byteArrayOf(9, 0xa6.toByte(), 0x1e, 0x7d, 1)).putInt(0x30, 0x140).putInt(0x38, 0x1a0).putInt(0x3c, packed.size)
            putInt(0x40, size ?: unpacked.size).putInt(0x44, count)
            position(0x60)
            put("Name: 银行\r\nType: 语言".toByteArray(Charsets.UTF_16LE))
            position(0x1a0)
            put(packed)
        }
    }

    private fun bytes(write: ByteBuffer.() -> Unit) = ByteBuffer.allocate(200_000).order(ByteOrder.LITTLE_ENDIAN).apply(write).run { array().copyOf(position()) }

    @Test
    fun `the dictionaries of Sogou and QQ bring their Pinyin`() {
        for (kind in listOf(0x44, 0x45, 0xd2)) { // those with single letters among their syllables begin later
            val file = read(sogou(kind, "yin hang" to listOf("银行"), "chong hang" to listOf("重行", "虫航"), "K la" to listOf("K拉", "k拉"), "xing" to listOf("星")))
            assertEquals(listOf("银行 yin hang", "重行 chong hang", "虫航 chong hang", "K拉 K la"), file.spelled())
            assertEquals(2, file.leftOut)
        }
    }

    @Test
    fun `and so do those of Baidu`() {
        val file = read(baidu("银行" to listOf(22, 19, 5, 3), "重行" to listOf(6, 8, 21, 7), "中国" to listOf(19, 8, 99, -1), "原神" to listOf(22, 10, 18, 15), mixed = listOf("K国", "卡Kk", "国K拉", "KK")))
        assertEquals("a guess where it has none", listOf("银行 yin hang", "重行 chong xing", "中国 zhong guo", "原神 yuan shen", "K国 K guo", "国K拉 guo K la"), file.spelled())
        assertEquals("a small letter, and no Chinese at all", 2, file.leftOut)
    }

    @Test
    fun `and the older ones of QQ`() {
        val file = read(oldQQ("银行" to "yin'hang", "重行" to "chong'hang", "中国" to "zhong", "K拉" to "K'la", "国k" to "guo'k"))
        assertEquals(listOf("银行 yin hang", "重行 chong hang", "中国 zhong guo", "K拉 K la"), file.spelled())
        assertEquals(1, file.leftOut)
    }

    @Test
    fun `an older one that is damaged, too`() {
        val good = oldQQ("银行" to "yin'hang", "重行" to "chong'hang", more = ByteArray(3000) { (it * it / 7).toByte() })
        val changed = good.copyOf().also { it[it.lastIndex] = (it.last() + 1).toByte() } // the sum at the end
        for (file in listOf(good.copyOf(good.size - 200), changed)) assertEquals(listOf("银行 yin hang", "重行 chong hang"), read(file).spelled())
        read(oldQQ("银行" to "yin'hang", count = 3, size = 60)).let { assertEquals(listOf("银行 yin hang"), it.spelled()).also { _ -> assertEquals(2, it.leftOut) } }
        for (size in listOf(8, 0x42, 0x46, 0x120, 0x1a1, 0x1a4)) assertThrows("$size", WordFileException::class.java) { read(good.copyOf(size)) }
        val random = java.util.Random(7)
        repeat(2000) {
            val other = good.copyOf().also { all -> repeat(1 + it % 8) { all[if (it == 0) 0x38 + random.nextInt(16) else random.nextInt(all.size)] = random.nextInt().toByte() } }
            try { read(other) } catch (_: WordFileException) { }
        }
    }

    @Test(timeout = 20_000)
    fun `nor does one that says it has more words than there is room for`() {
        // All of them are one word, and everything else is packed to nearly nothing
        val zeros = oldQQ("银行" to "yin'hang", more = ByteArray(60 shl 20), count = 200_000_000, size = Int.MAX_VALUE)
        assertEquals(listOf("银行 yin hang"), read(zeros).spelled())
    }

    @Test
    fun `a damaged dictionary is read up to there`() {
        val sogou = sogou(0x44, "yin hang" to listOf("银行"), "chong hang" to listOf("重行", "虫航")).dropLast(30).toByteArray()
        read(sogou).let { assertEquals(listOf("银行 yin hang", "重行 chong hang"), it.spelled()).also { _ -> assertEquals(1, it.leftOut) } }
        val baidu = baidu("银行" to listOf(22, 19, 5, 3), "中国" to listOf(19, 8, 4, 26)).dropLast(23).toByteArray()
        read(baidu).let { assertEquals(listOf("银行 yin hang"), it.spelled()).also { _ -> assertEquals(1, it.leftOut) } }
        val random = java.util.Random(7)
        for ((file, words) in listOf(sogou to 0x1560, baidu to 0x352)) {
            for (size in listOf(8, 0x42, 0x74, 0x122, 0x128, 0x340, 0x1542, words).filter { it <= words }) assertEquals("$size", WordFileProblem.NO_WORDS, problemOf(file.copyOf(size)))
            repeat(2000) { // whatever is in it, it ends
                val other = file.copyOf().also { all -> repeat(8) { all[8 + random.nextInt(all.size - 8)] = random.nextInt().toByte() } }
                try { read(other) } catch (_: WordFileException) { }
            }
        }
    }

    @Test(timeout = 20_000)
    fun `a file made to keep the phone busy does not`() {
        // 16 MB of words without a character, each with the syllables of a long word or of a book
        val head = sogou(0x44, syllables = listOf("a11111") + (1..3).map { "a" + "1".repeat(8000 * it) }).dropLast(20).toByteArray()
        ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN).putInt(0x120, 60)
        for (count in listOf(20, 32767)) {
            val group = ByteBuffer.allocate(4 + 2 * count + 4 * 65535).order(ByteOrder.LITTLE_ENDIAN).putShort(-1).putShort((2 * count).toShort()).array()
            assertEquals(WordFileProblem.NO_WORDS, problemOf(head + ByteArray(60 * group.size) { group[it % group.size] }))
        }
    }

    @Test
    fun `other formats are no text`() {
        assertEquals(WordFileProblem.NO_TEXT, problemOf(byteArrayOf('P'.code.toByte(), 'K'.code.toByte(), 3, 4) + ByteArray(5000) { (it * 31).toByte() }))
        assertEquals(WordFileProblem.NO_TEXT, problemOf(java.util.Random(7).let { random -> ByteArray(100_000).also(random::nextBytes) }))
    }

    @Test
    fun `an empty file has no words`() {
        for (text in listOf("", "\n\n", "\uFEFF", "hello world", "---", "...", "# 原神")) assertEquals(text, WordFileProblem.NO_WORDS, problemOf(text.toByteArray()))
    }

    @Test
    fun `no more is taken than there is room for`() {
        val file = read("芙宁娜\n原神\n中国\n银行\n原神", room = 2)
        assertEquals(listOf("芙宁娜", "原神"), file.words.map { it.text })
        assertEquals(3, file.leftOut)
    }

    @Test
    fun `a file without an end is cut`() {
        val endless = object : java.io.InputStream() {
            private val line = "芙宁娜 fu ning na\n".toByteArray()
            private var at = 0
            override fun read() = line[at++ % line.size].toInt() and 0xff
            override fun read(bytes: ByteArray, from: Int, count: Int): Int {
                for (i in 0 until count) bytes[from + i] = read().toByte()
                return count
            }
        }
        val file = wordsIn(endless, readings, 1000)
        assertEquals(1, file.words.size)
        assertTrue(file.isCut)
    }
}
