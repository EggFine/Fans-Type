package com.eggfine.fanstype.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.eggfine.fanstype.R
import com.eggfine.fanstype.engine.DoublePinyin
import com.eggfine.fanstype.engine.Spelling
import com.eggfine.fanstype.keyboard.Board
import com.eggfine.fanstype.keyboard.KeyAction
import com.eggfine.fanstype.keyboard.KeyboardLayout
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The way to the [SchemePage]. */
@Composable
internal fun SchemeRow(preferences: Preferences, onClick: () -> Unit) {
    val conflicts = preferences.scheme.conflicts.size
    ArrowPreference(
        stringResource(R.string.scheme), summary = stringResource(R.string.scheme_summary),
        endActions = { if (conflicts > 0) Value(pluralStringResource(R.plurals.scheme_conflicts_short, conflicts, conflicts)) }, onClick = onClick,
    )
}

/** The user makes a scheme of double Pinyin: first a sound, then the key for it on the keyboard above. */
@Composable
internal fun SchemePage(settings: SettingsState, onBack: () -> Unit) {
    val preferences = settings.current
    val scheme = preferences.scheme
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    var wanted by rememberSaveable { mutableStateOf<Spelling?>(null) }
    var latest by rememberSaveable { mutableStateOf<Spelling?>(null) }
    fun begin(base: Spelling) {
        latest = base
        preferences.scheme = DoublePinyin.BUILT_IN.getValue(base)
    }
    // With every letter and the semicolon, whatever the user has made of this page of keys
    val rows = KeyboardLayout.Letters.withSemicolon().rows
    val keys = rows.flatten()
    SettingsPage(
        stringResource(R.string.scheme), onBack,
        pinned = {
            KeyboardPreview(
                settings, design = settings.design.with(Board.LETTERS, rows), words = emptyList(), spelling = Spelling.CUSTOM,
                picked = picked?.let { sound -> keys.indexOfFirst { it.label == scheme.keys[sound] } } ?: -1,
                onPick = { index ->
                    val key = keys[index].takeIf { it.action == KeyAction.TEXT }?.label.orEmpty()
                    val sound = picked
                    if (sound != null && DoublePinyin.canBeOn(sound, key)) preferences.scheme = scheme.with(sound, key)
                },
            )
        },
    ) {
        Group {
            Note(stringResource(R.string.scheme_hint))
            val bases = DoublePinyin.BUILT_IN.keys.toList()
            // Two of them are the same: then it is the one that the user has just chosen
            val base = (listOfNotNull(latest) + bases).find { DoublePinyin.BUILT_IN[it] == scheme }
            val own = stringResource(R.string.scheme_own)
            OverlayDropdownPreference(
                bases.map { stringResource(it.title) } + if (base == null) listOf(own) else emptyList(),
                if (base == null) bases.size else bases.indexOf(base), stringResource(R.string.scheme_base),
                onSelectedIndexChange = { index ->
                    val new = bases.getOrNull(index)
                    if (new != null && base == null) wanted = new else if (new != null) begin(new)
                },
            )
        }
        val conflicts = scheme.conflicts.entries.toList()
        Group(stringResource(R.string.scheme_initials)) { Sounds(DoublePinyin.INITIALS, scheme, picked) { picked = it } }
        Group(stringResource(R.string.scheme_finals)) {
            Sounds(DoublePinyin.FINALS.filter { it != DoublePinyin.ER || scheme.zero.isNotEmpty() }, scheme, picked) { picked = it }
        }
        Group {
            val choices = (listOf("") + DoublePinyin.VOWELS + scheme.zero).distinct()
            OverlayDropdownPreference(
                choices.map { if (it.isEmpty()) stringResource(R.string.scheme_first_letter) else stringResource(R.string.scheme_zero_key, it.uppercase()) },
                choices.indexOf(scheme.zero), stringResource(R.string.scheme_zero),
                summary = stringResource(if (DoublePinyin.ZERO in scheme.conflictingSounds) R.string.scheme_conflict else R.string.scheme_zero_summary),
                onSelectedIndexChange = { preferences.scheme = scheme.with(DoublePinyin.ZERO, choices[it]) },
            )
        }
        // At the end, so that nothing moves below the finger while the user goes on
        if (conflicts.isNotEmpty()) Group(pluralStringResource(R.plurals.scheme_conflicts, conflicts.size, conflicts.size)) {
            Note(stringResource(R.string.scheme_conflicts_hint))
            for ((typed, syllables) in conflicts.take(MOST_CONFLICTS)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                    Text(typed.uppercase(), Modifier.weight(1f), color = MiuixTheme.colorScheme.error, style = MiuixTheme.textStyles.body1)
                    Text(syllables.joinToString("  "), Modifier.weight(4f), style = MiuixTheme.textStyles.body1)
                }
            }
            val others = conflicts.size - MOST_CONFLICTS
            if (others > 0) Note(pluralStringResource(R.plurals.scheme_more_conflicts, others, others)) else Spacer(Modifier.padding(4.dp))
        }
        wanted?.let { new ->
            ConfirmDialog(
                stringResource(new.title), stringResource(R.string.scheme_replace), onDismiss = { wanted = null },
                onConfirm = {
                    wanted = null
                    begin(new)
                },
            )
        }
    }
}

/** Each with its key. One that makes two syllables the same is marked. */
@Composable
private fun Sounds(sounds: List<String>, scheme: DoublePinyin, picked: String?, onPick: (String?) -> Unit) = Column(
    Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    for (row in sounds.chunked(COLUMNS)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (sound in row) Sound(sound, scheme, sound == picked, Modifier.weight(1f)) { onPick(sound.takeIf { it != picked }) }
            repeat(COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun Sound(sound: String, scheme: DoublePinyin, isPicked: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val isConflicting = sound in scheme.conflictingSounds
    val conflict = stringResource(R.string.scheme_conflict)
    val accent = if (isConflicting) colors.error else colors.primary
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier.clip(shape).background(if (isConflicting) accent.copy(alpha = 0.1f) else colors.onSurface.copy(alpha = 0.05f))
            .border(2.dp, if (isPicked) accent else Color.Transparent, shape)
            .selectable(isPicked, role = Role.RadioButton, onClick = onClick)
            .semantics { if (isConflicting) error(conflict) }
            .testTag("sound_$sound").padding(horizontal = 10.dp, vertical = 11.dp),
        Arrangement.SpaceBetween, Alignment.CenterVertically,
    ) {
        Text(sound, maxLines = 1, style = MiuixTheme.textStyles.body1)
        Text(scheme.keys.getValue(sound).uppercase(), color = accent, maxLines = 1, style = MiuixTheme.textStyles.body1)
    }
}

private const val COLUMNS = 4
private const val MOST_CONFLICTS = 8
