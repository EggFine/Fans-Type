package com.eggfine.fanstype.settings

import android.content.Context
import android.content.SharedPreferences.OnSharedPreferenceChangeListener
import com.eggfine.fanstype.engine.FuzzyPinyin

/** Where the keys go when one hand has to reach them all. */
enum class OneHanded { OFF, LEFT, RIGHT }

/** What the user has chosen on the settings page. The page and the keyboard run in the same process. */
class Preferences(context: Context) {
    private val store = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var vibrate: Boolean
        get() = store.getBoolean("vibrate", true)
        set(on) = store.edit().putBoolean("vibrate", on).apply()

    var sound: Boolean
        get() = store.getBoolean("sound", false)
        set(on) = store.edit().putBoolean("sound", on).apply()

    var enlarge: Boolean
        get() = store.getBoolean("enlarge", true)
        set(on) = store.edit().putBoolean("enlarge", on).apply()

    var oneHanded: OneHanded
        get() = store.getString("one_handed", null).let { name -> OneHanded.entries.find { it.name == name } } ?: OneHanded.OFF
        set(side) = store.edit().putString("one_handed", side.name).apply()

    val fuzzy: Set<FuzzyPinyin> get() = FuzzyPinyin.entries.filterTo(mutableSetOf(), ::isFuzzy)

    fun isFuzzy(sound: FuzzyPinyin) = store.getBoolean(FUZZY + sound.id, false)

    fun setFuzzy(sound: FuzzyPinyin, on: Boolean) = store.edit().putBoolean(FUZZY + sound.id, on).apply()

    /**
     * Calls back on the main thread after every change, and says whether it is about the fuzzy sounds.
     * Stops when the returned function is called.
     */
    fun observe(onChange: (isFuzzy: Boolean) -> Unit): () -> Unit {
        val listener = OnSharedPreferenceChangeListener { _, key -> onChange(key == null || key.startsWith(FUZZY)) }
        store.registerOnSharedPreferenceChangeListener(listener)
        // This function also keeps the listener alive, to which the store has only a weak reference
        return { store.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    private companion object {
        const val FUZZY = "fuzzy_"
    }
}
