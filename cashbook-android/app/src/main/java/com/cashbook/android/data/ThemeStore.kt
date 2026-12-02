package com.cashbook.android.data

import android.content.Context
import com.cashbook.android.ui.theme.ThemeMode

class ThemeStore(context: Context) {
    private val prefs = context.getSharedPreferences("cashbook_settings", Context.MODE_PRIVATE)

    fun load(): ThemeMode = runCatching {
        ThemeMode.valueOf(prefs.getString(KEY, ThemeMode.LIGHT.name)!!)
    }.getOrDefault(ThemeMode.LIGHT)

    fun save(mode: ThemeMode) {
        prefs.edit().putString(KEY, mode.name).apply()
    }

    private companion object {
        const val KEY = "theme"
    }
}
