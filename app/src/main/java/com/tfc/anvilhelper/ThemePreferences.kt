package com.tfc.anvilhelper

import android.content.Context
import android.widget.Button
import androidx.appcompat.app.AppCompatDelegate

/** Persist theme choice in SharedPreferences and apply it to all Activities. */
object ThemePreferences {
    private const val PREFS_NAME = "anvil_settings"
    private const val KEY_DARK_THEME = "dark_theme"

    fun isDark(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DARK_THEME, true)

    fun apply(context: Context) {
        val mode = if (isDark(context)) AppCompatDelegate.MODE_NIGHT_YES
                   else AppCompatDelegate.MODE_NIGHT_NO
        if (AppCompatDelegate.getDefaultNightMode() != mode) {
            AppCompatDelegate.setDefaultNightMode(mode)
        }
    }

    fun bindToggle(context: Context, button: Button) {
        button.text = if (isDark(context)) "☀" else "☾"
        button.setOnClickListener {
            val nextDark = !isDark(context)
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_DARK_THEME, nextDark).apply()
            AppCompatDelegate.setDefaultNightMode(
                if (nextDark) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
            )
        }
    }
}
