package com.eggfine.fanstype.engine

import java.nio.charset.Charset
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

    @Test
    fun `dictionaries of other keyboards are no text`() {
        val scel = byteArrayOf(0x40, 0x15, 0, 0, 0x44, 0x43, 0x53, 1, 1, 0, 0, 0) + ByteArray(300) + "中国银行".toByteArray(Charsets.UTF_16LE)
        assertEquals(WordFileProblem.NO_TEXT, problemOf(scel))
        assertEquals(WordFileProblem.NO_TEXT, problemOf("biptbdsw".toByteArray() + ByteArray(64) { it.toByte() } + "中国银行".toByteArray(Charsets.UTF_16LE)))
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
