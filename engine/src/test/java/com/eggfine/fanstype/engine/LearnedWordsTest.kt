package com.eggfine.fanstype.engine

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class LearnedWordsTest {
    private val header = "# Rime user dictionary\n#@/db_name\trime_ice\n#@/db_type\tuserdb\n#@/rime_version\t1.19.1\n#@/tick\t53\n"

    @Test
    fun wordsAreCountedWithoutTheForgottenOnes() {
        assertEquals(0, countWords(header.encodeToByteArray()))
        val words = "ni hao \t你好\tc=23 d=21.2133 t=50\nshi shi \t实时\tc=-2 d=1.87311 t=29\ntai pu \t太仆\tc=0 d=1e-05 t=11\n"
        assertEquals(2, countWords((header + words).encodeToByteArray()))
        assertEquals("not a word", 0, countWords((header + "ni hao\nni \t你\tc=x d=1 t=1\n").encodeToByteArray()))
    }

    @Test
    fun anythingElseIsRefused() {
        val others = listOf(
            "", "ni hao \t你好\tc=1 d=1 t=1\n", "{\"phrases\":[]}", "PK\u0003\u0004\u0000\t \t",
            header.replace("rime_ice", "luna_pinyin"), header.replace("userdb", "tabledb"), header.substringBefore("#@/tick"),
            header.replace("53", "18446744073709551615"),
        )
        for (other in others) assertThrows(other, IOException::class.java) { countWords(other.encodeToByteArray()) }
    }
}
