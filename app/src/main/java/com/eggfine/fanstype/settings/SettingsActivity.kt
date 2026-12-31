package com.eggfine.fanstype.settings

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import com.eggfine.fanstype.R
import com.eggfine.fanstype.engine.FuzzyPinyin
import com.eggfine.fanstype.engine.RimeEngine
import kotlin.concurrent.thread

/** Walks the user through the two steps Android requires before a new keyboard can be used. */
class SettingsActivity : Activity() {
    private var stopObserving = {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        findViewById<Button>(R.id.enable).setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        findViewById<Button>(R.id.select).setOnClickListener {
            getSystemService(InputMethodManager::class.java).showInputMethodPicker()
        }
        findViewById<Button>(R.id.licenses).setOnClickListener { showLicenses() }
        keepCursorInView()
        showChoices()
        // While the user is still reading, so that Chinese works from the first word on
        if (savedInstanceState == null) thread { runCatching { RimeEngine.prepare(applicationContext) } }
    }

    /** The keyboard may cover the line being typed, for one when the screen is turned. */
    private fun keepCursorInView() {
        val page = findViewById<ScrollView>(R.id.page)
        val field = findViewById<EditText>(R.id.try_it)
        page.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            val isTyping = field.hasFocus() && page.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true
            if (isTyping && bottom - top != oldBottom - oldTop) page.post { field.bringPointIntoView(field.selectionEnd) }
        }
    }

    private fun showChoices() {
        val preferences = Preferences(this)
        val keys = findViewById<LinearLayout>(R.id.keys)
        addSwitch(keys, getString(R.string.vibrate), preferences.vibrate) { preferences.vibrate = it }
        addSwitch(keys, getString(R.string.sound), preferences.sound) { preferences.sound = it }
        addSwitch(keys, getString(R.string.enlarge), preferences.enlarge) { preferences.enlarge = it }

        val sides = findViewById<RadioGroup>(R.id.one_handed)
        val buttons = mapOf(R.id.one_handed_off to OneHanded.OFF, R.id.one_handed_left to OneHanded.LEFT, R.id.one_handed_right to OneHanded.RIGHT)
        fun showSide() {
            sides.setOnCheckedChangeListener(null) // only what the user taps is a choice
            sides.check(buttons.entries.first { it.value == preferences.oneHanded }.key)
            sides.setOnCheckedChangeListener { _, button -> buttons[button]?.let { preferences.oneHanded = it } }
        }
        showSide()
        stopObserving = preferences.observe { if (it == Setting.OTHER) showSide() } // the keyboard can change it as well

        val fuzzy = findViewById<LinearLayout>(R.id.fuzzy)
        for (sound in FuzzyPinyin.entries) {
            addSwitch(fuzzy, sound.label, preferences.isFuzzy(sound)) { preferences.setFuzzy(sound, it) }
        }
    }

    private fun addSwitch(rows: LinearLayout, label: String, isOn: Boolean, onChange: (Boolean) -> Unit) {
        val switch = layoutInflater.inflate(R.layout.setting_switch, rows, false) as Switch
        switch.text = label
        switch.isChecked = isOn
        switch.setOnCheckedChangeListener { _, on -> onChange(on) }
        rows.addView(switch)
    }

    override fun onDestroy() {
        stopObserving()
        super.onDestroy()
    }

    /** The files engine/native/build.sh collects from what it compiles. */
    private fun showLicenses() {
        val files = assets.list("licenses").orEmpty()
        AlertDialog.Builder(this)
            .setTitle(R.string.licenses_intro)
            .setItems(files.map { it.removeSuffix(".txt") }.toTypedArray()) { _, which ->
                val text = assets.open("licenses/${files[which]}").bufferedReader().use { it.readText() }
                AlertDialog.Builder(this).setMessage(text).setPositiveButton(android.R.string.ok, null).show()
            }
            .show()
    }

    /** The keyboard picker is a dialog: closing it returns the focus without resuming the activity. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) showProgress()
    }

    private fun showProgress() {
        val enabled = getSystemService(InputMethodManager::class.java).enabledInputMethodList
            .any { it.packageName == packageName }
        val current = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        val selected = enabled && current?.let(ComponentName::unflattenFromString)?.packageName == packageName
        findViewById<Button>(R.id.enable).setText(if (enabled) R.string.enable_done else R.string.enable)
        findViewById<Button>(R.id.select).apply {
            isEnabled = enabled
            setText(if (selected) R.string.select_done else R.string.select)
        }
    }
}
