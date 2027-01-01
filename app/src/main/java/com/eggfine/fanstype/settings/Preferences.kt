package com.eggfine.fanstype.settings

import android.content.Context
import android.content.SharedPreferences.OnSharedPreferenceChangeListener
import com.eggfine.fanstype.design.Design
import com.eggfine.fanstype.design.designOf
import com.eggfine.fanstype.design.toJson
import com.eggfine.fanstype.engine.DoublePinyin
import com.eggfine.fanstype.engine.EngineChoices
import com.eggfine.fanstype.engine.FuzzyPinyin
import com.eggfine.fanstype.engine.Phrase
import com.eggfine.fanstype.engine.Pin
import com.eggfine.fanstype.engine.RimeEngine
import com.eggfine.fanstype.engine.Spelling
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty
import org.json.JSONObject

/** Where the keys go when one hand has to reach them all. */
enum class OneHanded { OFF, LEFT, RIGHT }

/** Where the keyboard is: at the bottom of the screen, on a card that floats over the app, or in two halves at the edges. */
enum class Form { DOCKED, FLOATING, SPLIT }

/** What a changed setting is about. */
enum class Setting { ENGINE, DESIGN, OTHER }

/** What the user has chosen on the settings page. The page and the keyboard run in the same process. */
class Preferences(context: Context) {
    private val store = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val clipStore = context.getSharedPreferences("clips", Context.MODE_PRIVATE)
    private val typedStore = context.getSharedPreferences("typed", Context.MODE_PRIVATE)
    private val windowStore = context.getSharedPreferences("window", Context.MODE_PRIVATE)

    var vibrate: Boolean
        get() = store.getBoolean("vibrate", true)
        set(on) = store.edit().putBoolean("vibrate", on).apply()

    var sound: Boolean
        get() = store.getBoolean("sound", false)
        set(on) = store.edit().putBoolean("sound", on).apply()

    var enlarge: Boolean
        get() = store.getBoolean("enlarge", true)
        set(on) = store.edit().putBoolean("enlarge", on).apply()

    var traditional: Boolean
        get() = store.getBoolean("traditional", false)
        set(on) = store.edit().putBoolean("traditional", on).apply()

    /** Whether to offer the next word, and what a sum comes to. */
    var suggests: Boolean
        get() = store.getBoolean("suggest", true)
        set(on) = store.edit().putBoolean("suggest", on).apply()

    /** Whether a finger that slides over the letters of an English word writes it. */
    var glides: Boolean
        get() = store.getBoolean("glide", false)
        set(on) = store.edit().putBoolean("glide", on).apply()

    /** Whether a space goes between Chinese and the letters or digits next to it. */
    var spacesOut: Boolean
        get() = store.getBoolean("space_out", false)
        set(on) = store.edit().putBoolean("space_out", on).apply()

    /** Whether sliding up on a key types the sign in its corner. */
    var swipeUp: Boolean
        get() = store.getBoolean("swipe_up", true)
        set(on) = store.edit().putBoolean("swipe_up", on).apply()

    /** Whether sliding from Backspace to the left clears the text. */
    var swipeToClear: Boolean
        get() = store.getBoolean("swipe_to_clear", true)
        set(on) = store.edit().putBoolean("swipe_to_clear", on).apply()

    var oneHanded: OneHanded
        get() = store.getString("one_handed", null).let { name -> OneHanded.entries.find { it.name == name } } ?: OneHanded.OFF
        set(side) = store.edit().putString("one_handed", side.name).apply { if (side != OneHanded.OFF) remove("form") }.apply()

    /** Never anything else than docked for one hand: choosing the one ends the other. */
    var form: Form
        get() = store.getString("form", null).let { name -> Form.entries.find { it.name == name } } ?: Form.DOCKED
        set(form) = store.edit().putString("form", form.name).remove("one_handed").apply()

    /** The latest first. */
    var recentEmoji: List<String>
        get() = store.getString("recent_emoji", null)?.split(' ').orEmpty()
        set(emoji) = store.edit().putString("recent_emoji", emoji.take(RECENT_EMOJI).joinToString(" ")).apply()

    var recentKaomoji by recent("recent_kaomoji")
    var recentSigns by recent("recent_signs")

    /** One in each line, as there may be spaces in them. The latest first. */
    private fun recent(key: String) = object : ReadWriteProperty<Preferences, List<String>> {
        override fun getValue(thisRef: Preferences, property: KProperty<*>) = store.getString(key, null)?.split('\n').orEmpty()
        override fun setValue(thisRef: Preferences, property: KProperty<*>, value: List<String>) =
            store.edit().putString(key, value.take(RECENT_EMOJI).joinToString("\n")).apply()
    }

    /** Whether to keep what the user copies. Off until they ask for it, as that can be anything. Turning it off deletes the [clips]. */
    var keepsClips: Boolean
        get() = store.getBoolean("clips", false)
        set(on) {
            if (!on) clips = emptyList() // first, as others are told about the switch
            store.edit().putBoolean("clips", on).apply()
        }

    /** Never leave this phone, just like the [phrases]. */
    var clips: List<Clip>
        get() = clipsOf(clipStore.getString("clips", null))
        set(clips) = clipStore.edit().putString("clips", clips.toJson()).apply()

    /** Whether to count what is typed. Off until the user asks for it. */
    var countsTyping: Boolean
        get() = store.getBoolean("count_typing", false)
        set(on) = store.edit().putBoolean("count_typing", on).apply()

    /** Only numbers, which never leave this phone. */
    var typed: TypedHistory
        get() = typedHistoryOf(typedStore.getString("days", null))
        set(history) = typedStore.edit().putString("days", history.toText()).apply()

    /** Like [observe], for [typed] alone. */
    fun observeTyped(onChange: () -> Unit): () -> Unit {
        val listener = OnSharedPreferenceChangeListener { _, _ -> onChange() }
        typedStore.registerOnSharedPreferenceChangeListener(listener)
        return { typedStore.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    /**
     * What was below the keys when they were last on screen, upright: how many pixels, and whether there was only the line
     * for gestures. Nobody has chosen this, so [observe] does not tell.
     */
    var spaceBelow: Pair<Int, Boolean>
        get() = windowStore.getInt("below", 0) to windowStore.getBoolean("gesture_line", false)
        set(space) = windowStore.edit().putInt("below", space.first).putBoolean("gesture_line", space.second).apply()

    /** Where the user has left the floating keyboard, as parts of the room for it: from the left and from the top. Nobody is told either. */
    fun floatsAt(isUpright: Boolean) = placeKey(isUpright).let { windowStore.getFloat("${it}_x", 0.5f) to windowStore.getFloat("${it}_y", 1f) }

    fun keepFloatsAt(isUpright: Boolean, place: Pair<Float, Float>) =
        placeKey(isUpright).let { windowStore.edit().putFloat("${it}_x", place.first).putFloat("${it}_y", place.second).apply() }

    /** How wide the user has made the floating keyboard, in dp, or 0 for as wide as usual. */
    fun floatWidth(isUpright: Boolean) = windowStore.getFloat("${placeKey(isUpright)}_width", 0f)

    fun keepFloatWidth(isUpright: Boolean, width: Float) = windowStore.edit().putFloat("${placeKey(isUpright)}_width", width).apply()

    private fun placeKey(isUpright: Boolean) = if (isUpright) "float_upright" else "float_sideways"

    /** How the user has made the keyboard their own. */
    var design: Design
        get() = store.getString(DESIGN, null)?.let { runCatching { designOf(JSONObject(it)) }.getOrNull() } ?: Design()
        set(design) = store.edit().putString(DESIGN, design.toJson().toString()).apply()

    var spelling: Spelling
        get() = store.getString(SPELLING, null).let { id -> Spelling.entries.find { it.id == id } } ?: Spelling.FULL
        set(spelling) {
            val old = this.spelling
            val editor = store.edit().putString(SPELLING, spelling.id)
            if (spelling.letterKeys.isNotEmpty()) editor.putString(FEW_KEYS, spelling.id)
            // The first time, one's own scheme is the one that was in use
            if (spelling == Spelling.CUSTOM && !store.contains(SCHEME)) DoublePinyin.BUILT_IN[old]?.let { editor.putString(SCHEME, it.toString()) }
            editor.apply()
        }

    /** What the user types on fewer keys with, the last time they did. */
    val fewKeys: Spelling
        get() = store.getString(FEW_KEYS, null).let { id -> Spelling.entries.find { it.id == id } } ?: Spelling.NINE_KEYS

    /** For [Spelling.CUSTOM]. */
    var scheme: DoublePinyin
        get() = store.getString(SCHEME, null)?.let(DoublePinyin::parse) ?: DoublePinyin.BUILT_IN.getValue(Spelling.FLYPY)
        set(scheme) = store.edit().putString(SCHEME, scheme.toString()).apply()

    val fuzzy: Set<FuzzyPinyin> get() = FuzzyPinyin.entries.filterTo(mutableSetOf(), ::isFuzzy)

    fun isFuzzy(sound: FuzzyPinyin) = store.getBoolean(FUZZY + sound.id, false)

    fun setFuzzy(sound: FuzzyPinyin, on: Boolean) = store.edit().putBoolean(FUZZY + sound.id, on).apply()

    /** Apart from the design, as that is passed on to others: a phrase may be an address or a number of an account. */
    var phrases: List<Phrase>
        get() = phrasesOf(store.getString(PHRASES, null))
        set(phrases) = store.edit().putString(PHRASES, phrases.toJson()).apply()

    /** The words that come first, the latest first. Not in the design either. */
    var pins: List<Pin>
        get() = pinsOf(store.getString(PINS, null))
        set(pins) = store.edit().putString(PINS, pins.toJson()).apply()

    /** To be called after [RimeEngine.importWords] as well: the keyboard starts its engine anew, which then takes the words in. */
    fun addImported(newPhrases: List<Phrase>, newPins: List<Pin> = emptyList()) =
        store.edit().putString(PHRASES, (phrases + newPhrases).distinct().toJson()).putString(PINS, (pins + newPins).distinct().toJson())
            .putInt(IMPORTS, store.getInt(IMPORTS, 0) + 1).apply()

    /** To be called after a change to ImportedWords: the keyboard starts its engine anew, which then knows them. */
    fun restartEngine() = store.edit().putInt(IMPORTS, store.getInt(IMPORTS, 0) + 1).apply()

    val engineChoices get() = EngineChoices(spelling, fuzzy, phrases, scheme.takeIf { spelling == Spelling.CUSTOM })

    /**
     * Calls back on the main thread after every change.
     * Stops when the returned function is called.
     */
    fun observe(onChange: (Setting) -> Unit): () -> Unit {
        val listener = OnSharedPreferenceChangeListener { _, key ->
            onChange(
                when {
                    key == null || key.startsWith(FUZZY) || key == PHRASES || key == SPELLING || key == SCHEME || key == IMPORTS -> Setting.ENGINE
                    key == DESIGN -> Setting.DESIGN
                    else -> Setting.OTHER
                },
            )
        }
        store.registerOnSharedPreferenceChangeListener(listener)
        // This function also keeps the listener alive, to which the store has only a weak reference
        return { store.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    private companion object {
        const val RECENT_EMOJI = 40
        const val FUZZY = "fuzzy_"
        const val DESIGN = "design"
        const val PHRASES = "phrases"
        const val PINS = "pins"
        const val SPELLING = "spelling"
        const val FEW_KEYS = "few_keys"
        const val SCHEME = "double_pinyin"
        const val IMPORTS = "imports"
    }
}
