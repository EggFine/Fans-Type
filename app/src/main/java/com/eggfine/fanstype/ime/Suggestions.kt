package com.eggfine.fanstype.ime

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

// What the keyboard offers behind text that is already in the field: dates and times for the words that ask for them, and
// what a sum comes to.

/** Dates and times that say the same as the word at the end of [text]. */
internal fun datesFor(text: String, now: LocalDateTime): List<String> {
    val day = DAYS.entries.find { text.endsWith(it.key) }?.let { now.toLocalDate().plusDays(it.value) }
    return when {
        day != null -> listOf(day.format(MONTH_AND_DAY), day.format(WEEKDAY), day.format(FULL_DATE))
        text.endsWith("现在") || text.endsWith("时间") -> listOf(now.format(TIME), now.format(if (now.minute == 0) HOUR_IN_WORDS else TIME_IN_WORDS))
        text.endsWith("日期") -> now.toLocalDate().let { listOf(it.format(FULL_DATE), it.toString(), it.format(MONTH_AND_DAY)) }
        text.endsWith("星期") -> listOf(weekdayOf(now.toLocalDate()))
        else -> emptyList()
    }
}

/** For the few words that the keyboard makes up itself. What is typed goes through the engine. */
internal fun inTraditional(text: String) = text.map { SIMPLIFIED.indexOf(it).let { at -> if (at < 0) it else TRADITIONAL[at] } }.joinToString("")
internal fun inSimplified(text: String) = text.map { TRADITIONAL.indexOf(it).let { at -> if (at < 0) it else SIMPLIFIED[at] } }.joinToString("")
private const val SIMPLIFIED = "现时间后点贰叁陆万亿负"
private const val TRADITIONAL = "現時間後點貳參陸萬億負"

private val DAYS = linkedMapOf("大前天" to -3L, "前天" to -2L, "昨天" to -1L, "今天" to 0L, "明天" to 1L, "大后天" to 3L, "后天" to 2L)
private fun format(pattern: String) = DateTimeFormatter.ofPattern(pattern, Locale.CHINA)
private val MONTH_AND_DAY = format("M月d日")
private val FULL_DATE = format("yyyy年M月d日")
private val WEEKDAY = format("EEEE")
private val TIME = format("HH:mm")
private val TIME_IN_WORDS = format("H点mm分")
private val HOUR_IN_WORDS = format("H点整")
private fun weekdayOf(day: LocalDate) = day.format(WEEKDAY).removePrefix("星期")

/**
 * What the sum at the end of [text] comes to, which ends with an equals sign. For a number without anything to work out,
 * the same number in Chinese, as it is written on a receipt and as it is read.
 */
internal fun resultsFor(text: String): List<String> {
    if (!text.endsWith('=') && !text.endsWith('＝')) return emptyList()
    val before = text.dropLast(1)
    val end = before.takeLastWhile { it in "0123456789.+-*/()%×÷−（） ," }
    if (end.length >= LONGEST_SUM - 1) return emptyList() // it may have begun even earlier
    val whole = end.replace(SPACE_AROUND_SIGN, "$1").replace(COMMA_IN_NUMBER, "").trim()
    val digits = whole.substringAfterLast(' ').substringAfterLast(',') // others may be about something else
    // It would be a part of something else, such as a name or a longer number in another writing
    val previous = before.dropLast(end.length).lastOrNull().takeIf { digits == whole && !end.startsWith(' ') }
    if (previous != null && (previous.isLetterOrDigit() && previous < '\u0100' || previous in "_=#$&")) return emptyList()
    if (previous?.isLetter() == true && digits.firstOrNull() in "-−".toSet()) return emptyList() // 100元-20 has no number in front
    digits.toBigDecimalOrNull()?.let { number ->
        return if (digits.first().isDigit() && digits.last().isDigit()) listOfNotNull(amountInChinese(number), numberInChinese(number)) else emptyList()
    }
    val result = Sum(digits).result() ?: return emptyList()
    val written = written(result)
    return listOfNotNull(written, amountInChinese(result).takeIf { result.signum() > 0 })
}

private val SPACE_AROUND_SIGN = Regex(" *([-+*/×÷−()（）%]) *")
private val COMMA_IN_NUMBER = Regex("(?<=\\d),(?=\\d{3}(\\D|$))")

private fun written(number: BigDecimal): String {
    val rounded = number.setScale(minOf(DECIMALS, maxOf(0, number.scale())), RoundingMode.HALF_UP).stripTrailingZeros()
    return if (rounded.signum() != 0) rounded.toPlainString() else number.round(MathContext(DIGITS_OF_TINY)).stripTrailingZeros().toPlainString()
}

private const val DECIMALS = 8
private const val DIGITS_OF_TINY = 6

/** How much of the text in front of the equals sign is looked at. */
internal const val LONGEST_SUM = 100

/** Puts them behind the most likely words, which are wanted more often. */
internal fun List<String>.withDates(dates: List<String>) = (take(BEFORE_DATES) + dates + drop(BEFORE_DATES)).distinct()

private const val BEFORE_DATES = 3

/** Works out + - * / % and brackets, in the usual order. */
private class Sum(private val text: String) {
    private var at = 0

    /** Null when it makes no sense, or there is no result. */
    fun result(): BigDecimal? = try {
        terms().takeIf { at == text.length && it.precision() - it.scale() <= LONGEST_RESULT }
    } catch (_: ArithmeticException) {
        null
    } catch (_: NumberFormatException) {
        null
    }

    private fun take(signs: String) = text.getOrNull(at)?.takeIf { it in signs }?.also { at++ }

    private fun terms(): BigDecimal {
        var sum = factors()
        while (true) sum = if ((take("+-−") ?: return sum) == '+') sum.add(factors()) else sum.subtract(factors())
    }

    private fun factors(): BigDecimal {
        var product = signed()
        while (true) {
            product = if ((take("*×/÷") ?: return product) in "*×") product.multiply(signed(), EXACT) else product.divide(signed(), EXACT)
        }
    }

    private fun signed(): BigDecimal = if (take("-−") != null) signed().negate() else value()

    private fun value(): BigDecimal {
        var value = if (take("(（") != null) {
            terms().also { if (take(")）") == null) throw NumberFormatException() }
        } else {
            val start = at
            while (take("0123456789.") != null) Unit
            text.substring(start, at).toBigDecimal()
        }
        while (take("%") != null) value = value.movePointLeft(2)
        return value
    }

    private companion object {
        val EXACT = MathContext(30)
        const val LONGEST_RESULT = 20
    }
}

/** Such as 壹仟贰佰叁拾肆元伍角. Null for what cannot be paid. */
internal fun amountInChinese(number: BigDecimal): String? {
    val cents = number.setScale(2, RoundingMode.HALF_UP)
    if (cents.signum() <= 0 || cents.precision() > LONGEST_NUMBER) return null
    val whole = cents.toBigInteger().toString()
    val (tenths, hundredths) = cents.toPlainString().substringAfter('.').map { it - '0' }
    return buildString {
        if (whole != "0") append(wholeInChinese(whole, "零壹贰叁肆伍陆柒捌玖", "拾佰仟")).append('元')
        if (tenths > 0) append("零壹贰叁肆伍陆柒捌玖"[tenths]).append('角')
        if (hundredths > 0) {
            if (tenths == 0 && isNotEmpty()) append('零')
            append("零壹贰叁肆伍陆柒捌玖"[hundredths]).append('分')
        }
        if (hundredths == 0) append('整')
    }
}

/** Such as 一千二百三十四点五. Null for a longer one than anyone would read out. */
internal fun numberInChinese(number: BigDecimal): String? {
    val plain = number.toPlainString()
    if (number.precision() > LONGEST_NUMBER || plain.length > LONGEST_NUMBER) return null
    val whole = wholeInChinese(plain.substringBefore('.').trimStart('0').ifEmpty { "0" }, DIGITS, "十百千")
    val decimals = plain.substringAfter('.', "").map { DIGITS[it - '0'] }.joinToString("")
    // 十二 rather than 一十二, but only at the beginning
    return (if (whole.startsWith("一十")) whole.drop(1) else whole) + if (decimals.isEmpty()) "" else "点$decimals"
}

private const val DIGITS = "零一二三四五六七八九"
private const val LONGEST_NUMBER = 16

/** @param units for ten, a hundred and a thousand */
private fun wholeInChinese(number: String, digits: String, units: String): String {
    val out = StringBuilder()
    val groups = number.reversed().chunked(4).map { it.reversed() }
    var skipped = false // a zero is said once, however many there are, and not at the end
    for (index in groups.indices.reversed()) {
        val group = groups[index]
        if (index < groups.lastIndex && groups[index + 1].any { it != '0' }) skipped = false // 十万七千
        var isEmpty = true
        for ((i, digit) in group.withIndex()) {
            if (digit == '0') {
                skipped = true
                continue
            }
            if (skipped && out.isNotEmpty()) out.append(digits[0])
            skipped = false
            isEmpty = false
            out.append(digits[digit - '0'])
            val place = group.length - 1 - i
            if (place > 0) out.append(units[place - 1])
        }
        val isHundredMillions = index == 3 && groups[2].any { it != '0' } // 十二万三千亿, but 十二万亿
        if (!isEmpty) out.append(if (isHundredMillions) "万" else listOf("", "万", "亿", "万亿")[index])
    }
    return out.toString().ifEmpty { digits[0].toString() }
}
