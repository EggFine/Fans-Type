package com.eggfine.fanstype.ime

import java.math.BigDecimal
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class SuggestionsTest {
    private val now = LocalDateTime.of(2026, 12, 31, 9, 5)

    @Test
    fun datesForTheWordsThatAskForThem() {
        assertEquals(listOf("12月31日", "星期四", "2026年12月31日"), datesFor("今天", now))
        assertEquals("1月1日", datesFor("我们明天", now).first())
        assertEquals("1月3日", datesFor("大后天", now).first())
        assertEquals("1月2日", datesFor("后天", now).first())
        assertEquals("12月28日", datesFor("大前天", now).first())
        assertEquals(listOf("09:05", "9点05分"), datesFor("现在", now))
        assertEquals("9点整", datesFor("时间", now.withMinute(0)).last())
        assertEquals("2026-12-31", datesFor("日期", now)[1])
        assertEquals(listOf("四"), datesFor("星期", now))
        assertEquals(emptyList<String>(), datesFor("今天的", now))
        assertEquals(listOf("a", "b", "c", "9日", "d"), listOf("a", "b", "c", "d").withDates(listOf("9日")))
    }

    private fun result(text: String) = resultsFor(text).firstOrNull()

    @Test
    fun sums() {
        assertEquals("36", result("12*3="))
        assertEquals("7", result("1+2×3="))
        assertEquals("9", result("(1+2)*3="))
        assertEquals("0.3", result("0.1+0.2="))
        assertEquals("0.33333333", result("1÷3="))
        assertEquals("3", result("1/3*9="))
        assertEquals("100", result("50+50＝"))
        assertEquals("-3", result("2-5="))
        assertEquals("6", result("-2*-3="))
        assertEquals("15", result("30*50%="))
        assertEquals("1300", result("一共 1,200 + 100 ="))
        assertEquals("0", result("5-5="))
        assertEquals("6", result("3, 5+1="))
        assertEquals("1500", result("12*3=36 1200+300="))
        assertEquals("1234567", result("1,234,560+7="))
        assertEquals("30", result("x = 10 + 20 ="))
        assertEquals("0.00000000333333", result("1/300000000="))
    }

    @Test
    fun nothingForWhatIsNoSum() {
        for (text in listOf("", "=", "a=", "x1=", "a+1=", "1+=", "1/0=", "(1+2=", "1..2=", "()=", "url?a=1=", "-5=", "1+2", "9999999999*9999999999999=", "100元-20-30=", (1..13).joinToString("+") { "1234.56" } + "=")) {
            assertEquals(text, emptyList<String>(), resultsFor(text))
        }
        assertEquals(emptyList<String>(), resultsFor("(".repeat(99) + "="))
    }

    @Test
    fun numbersInChinese() {
        fun number(text: String) = numberInChinese(BigDecimal(text))
        assertEquals("零", number("0"))
        assertEquals("十二", number("12"))
        assertEquals("一百一十", number("110"))
        assertEquals("一千零五", number("1005"))
        assertEquals("一万零三百", number("10300"))
        assertEquals("十万零一", number("100001"))
        assertEquals("十万七千", number("107000"))
        assertEquals("一亿零五千", number("100005000"))
        assertEquals("一万亿零七千", number("1000000007000"))
        assertEquals("一亿零二万", number("100020000"))
        assertEquals("十二万零五十六亿", number("12005600000000"))
        assertEquals("十二万亿", number("12000000000000"))
        assertEquals("三点一四", number("3.14"))
        assertEquals("零点五", number("0.5"))
        assertEquals(null, number("12345678901234567"))
    }

    @Test
    fun amountsInChinese() {
        fun amount(text: String) = amountInChinese(BigDecimal(text))
        assertEquals("壹仟贰佰叁拾肆元伍角陆分", amount("1234.56"))
        assertEquals("壹仟元整", amount("1000"))
        assertEquals("壹拾元伍角整", amount("10.5"))
        assertEquals("叁元零伍分", amount("3.05"))
        assertEquals("伍分", amount("0.05"))
        assertEquals(null, amount("0"))
        assertEquals(listOf("壹仟贰佰元整", "一千二百"), resultsFor("1200="))
    }
}
