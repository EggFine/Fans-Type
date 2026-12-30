package com.eggfine.fanstype.settings

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import com.eggfine.fanstype.R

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
