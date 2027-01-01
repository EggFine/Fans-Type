package com.eggfine.fanstype.settings

import android.icu.text.CompactDecimalFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eggfine.fanstype.R
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * How much was typed.
 * @property characters Chinese ones
 * @property words in English, or in another language with letters
 * @property millis how long that took, without the pauses
 */
data class Typed(val characters: Int = 0, val words: Int = 0, val millis: Long = 0) {
    val count get() = characters + words

    /** How many of both in a minute, or null when it was too little to tell. */
    val speed get() = if (millis < ENOUGH || count == 0) null else (count * 60_000L / millis).toInt()

    operator fun plus(other: Typed) = Typed(characters + other.characters, words + other.words, millis + other.millis)

    private companion object {
        const val ENOUGH = 30_000L
    }
}

private const val MOST_DAYS = 400

/**
 * @property days by their number since 1970, as the calendar of the phone had it. After the clock was wrong, some may lie in the future.
 * @property earlier all before these together
 */
data class TypedHistory(val days: Map<Long, Typed> = emptyMap(), val earlier: Typed = Typed()) {
    val total get() = days.values.fold(earlier, Typed::plus)

    fun adding(new: Map<Long, Typed>): TypedHistory {
        val all = days.toMutableMap()
        for ((day, typed) in new) all.merge(day, typed, Typed::plus)
        val old = all.keys.sorted().dropLast(MOST_DAYS)
        return TypedHistory(all - old.toSet(), old.fold(earlier) { sum, day -> sum + all.getValue(day) })
    }

    /** So many days up to and with [today]. */
    fun lastDays(today: Long, count: Int = 7) = (today - count + 1..today).map { days[it] ?: Typed() }
}

/** One line for each day: its number, or a minus for all earlier ones, and the three numbers. */
internal fun TypedHistory.toText() =
    (listOf("-" to earlier) + days.map { (day, typed) -> "$day" to typed }).joinToString("\n") { (day, typed) -> "$day ${typed.characters} ${typed.words} ${typed.millis}" }

/** What is damaged is left out. */
internal fun typedHistoryOf(text: String?): TypedHistory {
    val lines = text.orEmpty().lines().mapNotNull { line ->
        val parts = line.split(' ').takeIf { it.size == 4 } ?: return@mapNotNull null
        val typed = Typed(parts[1].toIntOrNull() ?: return@mapNotNull null, parts[2].toIntOrNull() ?: return@mapNotNull null, parts[3].toLongOrNull() ?: return@mapNotNull null)
        parts[0] to typed
    }
    return TypedHistory(
        lines.mapNotNull { (day, typed) -> day.toLongOrNull()?.let { it to typed } }.toMap(), lines.find { it.first == "-" }?.second ?: Typed(),
    )
}

/** How much the user has typed, if they want to know. */
@Composable
internal fun TypedPage(settings: SettingsState, onBack: () -> Unit) = SettingsPage(stringResource(R.string.typed), onBack) {
    val preferences = settings.current
    var history by remember { mutableStateOf(preferences.typed) }
    DisposableEffect(preferences) {
        val stopObserving = preferences.observeTyped { history = preferences.typed }
        onDispose { stopObserving() }
    }
    Group {
        SwitchPreference(
            preferences.countsTyping, { preferences.countsTyping = it }, stringResource(R.string.typed_count), summary = stringResource(R.string.typed_count_summary),
        )
    }
    val total = history.total
    if (total == Typed()) {
        if (preferences.countsTyping) Group { Note(stringResource(R.string.typed_none)) }
        return@SettingsPage
    }
    val today = LocalDate.now()
    val week = history.lastDays(today.toEpochDay())
    Group(stringResource(R.string.typed_today)) { Numbers(week.last()) }
    Group(stringResource(R.string.typed_week)) { WeekChart(today, week) }
    Group(stringResource(R.string.typed_total)) {
        Numbers(total)
        val minutes = total.millis / 60_000
        BasicComponent(title = stringResource(R.string.typed_time), endActions = { Value(stringResource(R.string.hours_minutes, minutes / 60, minutes % 60)) })
    }
    Note(stringResource(R.string.typed_how))
    Group { DeleteRow(preferences) }
}

/** What counts, side by side. */
@Composable
private fun Numbers(typed: Typed) {
    val numbers = NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0])
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Number(numbers.format(typed.characters), stringResource(R.string.typed_characters), Modifier.weight(1f))
        Number(numbers.format(typed.words), stringResource(R.string.typed_words), Modifier.weight(1f))
        Number(typed.speed?.let(numbers::format) ?: "–", stringResource(R.string.typed_speed), Modifier.weight(1f))
    }
}

@Composable
private fun Number(value: String, name: String, modifier: Modifier) = Column(modifier.semantics(mergeDescendants = true) {}) {
    Text(value, style = MiuixTheme.textStyles.title3, fontWeight = FontWeight.Medium, maxLines = 1)
    Text(name, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, style = MiuixTheme.textStyles.footnote1)
}

/** A bar for each of the days up to [today], which a screen reader reads one by one. */
@Composable
private fun WeekChart(today: LocalDate, days: List<Typed>) {
    val locale = LocalConfiguration.current.locales[0]
    val short = remember(locale) { CompactDecimalFormat.getInstance(locale, CompactDecimalFormat.CompactStyle.SHORT) }
    val dates = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale) }
    val most = days.maxOf { it.count }.coerceAtLeast(1)
    val colors = MiuixTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp).padding(top = 14.dp, bottom = 12.dp), verticalAlignment = Alignment.Bottom) {
        days.forEachIndexed { index, typed ->
            val date = today.minusDays(days.size - 1L - index)
            val isToday = date == today
            val description = stringResource(R.string.typed_day, dates.format(date), typed.characters, typed.words)
            Column(Modifier.weight(1f).clearAndSetSemantics { contentDescription = description }, horizontalAlignment = Alignment.CenterHorizontally) {
                if (typed.count > 0) Text(short.format(typed.count), Modifier.padding(bottom = 4.dp), style = MiuixTheme.textStyles.footnote2, maxLines = 1)
                // At least a line for a day with anything at all
                val height = if (typed.count == 0) 0.dp else (HIGHEST * typed.count / most).coerceAtLeast(2.dp)
                Box(Modifier.width(22.dp).height(height).background(colors.primary, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)))
                Box(Modifier.fillMaxWidth().height(1.dp).background(colors.dividerLine))
                Text(
                    if (isToday) stringResource(R.string.typed_today) else date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale), Modifier.padding(top = 6.dp),
                    color = if (isToday) colors.onSurface else colors.onSurfaceVariantSummary, style = MiuixTheme.textStyles.footnote2, maxLines = 1,
                    fontWeight = if (isToday) FontWeight.Medium else null,
                )
            }
        }
    }
}

private val HIGHEST = 120.dp

@Composable
private fun DeleteRow(preferences: Preferences) {
    var asks by rememberSaveable { mutableStateOf(false) }
    ArrowPreference(
        stringResource(R.string.typed_delete), titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.error), onClick = { asks = true },
    )
    if (asks) {
        ConfirmDialog(
            stringResource(R.string.typed_delete), stringResource(R.string.typed_delete_warning), onDismiss = { asks = false },
            onConfirm = {
                asks = false
                preferences.typed = TypedHistory()
            },
        )
    }
}
