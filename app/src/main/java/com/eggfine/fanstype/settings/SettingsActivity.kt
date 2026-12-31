package com.eggfine.fanstype.settings

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Switch
import com.eggfine.fanstype.R
import com.eggfine.fanstype.engine.FuzzyPinyin

/** Walks the user through the two steps Android requires before a new keyboard can be used. */
class SettingsActivity : Activity() {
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
        showFuzzySounds()
    }

    private fun showFuzzySounds() {
        val preferences = Preferences(this)
        val rows = findViewById<LinearLayout>(R.id.fuzzy)
        for (sound in FuzzyPinyin.entries) {
            val switch = layoutInflater.inflate(R.layout.setting_switch, rows, false) as Switch
            switch.text = sound.label
            switch.isChecked = preferences.isFuzzy(sound)
            switch.setOnCheckedChangeListener { _, on -> preferences.setFuzzy(sound, on) }
            rows.addView(switch)
        }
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
