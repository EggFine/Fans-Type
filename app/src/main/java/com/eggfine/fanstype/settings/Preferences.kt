package com.eggfine.fanstype.settings

import android.content.Context
import android.content.SharedPreferences.OnSharedPreferenceChangeListener
import com.eggfine.fanstype.engine.FuzzyPinyin

/** What the user has chosen on the settings page. The page and the keyboard run in the same process. */
class Preferences(context: Context) {
    private val store = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    val fuzzy: Set<FuzzyPinyin> get() = FuzzyPinyin.entries.filterTo(mutableSetOf(), ::isFuzzy)

    fun isFuzzy(sound: FuzzyPinyin) = store.getBoolean(key(sound), false)

    fun setFuzzy(sound: FuzzyPinyin, on: Boolean) = store.edit().putBoolean(key(sound), on).apply()

    private fun key(sound: FuzzyPinyin) = "fuzzy_${sound.id}"

    /** Calls back on the main thread after every change. Keep the [listener]: only a weak reference is held here. */
    fun observe(listener: OnSharedPreferenceChangeListener) = store.registerOnSharedPreferenceChangeListener(listener)

    fun stopObserving(listener: OnSharedPreferenceChangeListener) =
        store.unregisterOnSharedPreferenceChangeListener(listener)
}
