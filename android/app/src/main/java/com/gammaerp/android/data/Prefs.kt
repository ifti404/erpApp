package com.gammaerp.android.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "gammaerp_prefs")

/** Lightweight UI preferences only — the shop itself lives in SQLite. */
@Singleton
class Prefs @Inject constructor(@ApplicationContext private val context: Context) {

    private object Keys {
        val THEME = stringPreferencesKey("theme_mode")
        val PALETTE = stringPreferencesKey("color_palette")
        val KPI = stringPreferencesKey("kpi_mode")
    }

    val themeMode: Flow<ThemeMode> = context.dataStore.data.map { ThemeMode.fromKey(it[Keys.THEME]) }
    val colorPalette: Flow<ColorPalette> = context.dataStore.data.map { ColorPalette.fromKey(it[Keys.PALETTE]) }

    val kpiMode: Flow<KpiMode> = context.dataStore.data.map {
        if (it[Keys.KPI] == KpiMode.AMOUNT.name) KpiMode.AMOUNT else KpiMode.COUNT
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME] = mode.name }
    }

    suspend fun setColorPalette(palette: ColorPalette) {
        context.dataStore.edit { it[Keys.PALETTE] = palette.name }
    }

    suspend fun setKpiMode(mode: KpiMode) {
        context.dataStore.edit { it[Keys.KPI] = mode.name }
    }
}
