package com.gammaerp.android.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "gammaerp_prefs")

/** Lightweight UI preferences only — the shop itself lives in SQLite. */
@Singleton
class Prefs @Inject constructor(@ApplicationContext private val context: Context) {

    private object Keys {
        val THEME = stringPreferencesKey("theme_mode")
        val PALETTE = stringPreferencesKey("color_palette")
        val KPI = stringPreferencesKey("kpi_mode")
        val VIBRATION = booleanPreferencesKey("vibration_enabled")
        val NAV_HINT = booleanPreferencesKey("nav_hint_seen")
        val BOTTOM_BAR = stringPreferencesKey("bottom_bar")

        val SYNC_URL = stringPreferencesKey("sync_url")
        val SYNC_ANON_KEY = stringPreferencesKey("sync_anon_key")
        val SYNC_ACCESS = stringPreferencesKey("sync_access_token")
        val SYNC_REFRESH = stringPreferencesKey("sync_refresh_token")
        val SYNC_EMAIL = stringPreferencesKey("sync_email")
        val SYNC_USER = stringPreferencesKey("sync_user_id")
        val SYNC_SHOP = stringPreferencesKey("sync_shop_id")
        val SYNC_CURSOR = stringPreferencesKey("sync_cursor")
        val SYNC_LAST = stringPreferencesKey("sync_last_at")
        val SYNC_EXPIRES = longPreferencesKey("sync_expires_at")
        val SYNC_DEVICE = intPreferencesKey("sync_device_index")
        val SYNC_OWNER = stringPreferencesKey("sync_is_owner")
    }

    val themeMode: Flow<ThemeMode> = context.dataStore.data.map { ThemeMode.fromKey(it[Keys.THEME]) }
    val colorPalette: Flow<ColorPalette> = context.dataStore.data.map { ColorPalette.fromKey(it[Keys.PALETTE]) }

    val kpiMode: Flow<KpiMode> = context.dataStore.data.map {
        if (it[Keys.KPI] == KpiMode.AMOUNT.name) KpiMode.AMOUNT else KpiMode.COUNT
    }

    val vibrationEnabled: Flow<Boolean> = context.dataStore.data.map { it[Keys.VIBRATION] ?: true }

    /** The one-time "swipe between tabs" line on the dashboard. */
    val navHintSeen: Flow<Boolean> = context.dataStore.data.map { it[Keys.NAV_HINT] ?: false }

    suspend fun setNavHintSeen(seen: Boolean) {
        context.dataStore.edit { it[Keys.NAV_HINT] = seen }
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

    suspend fun setVibrationEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.VIBRATION] = enabled }
    }

    /**
     * Which destinations sit in the bottom bar. The rest go into the More sheet.
     * Empty means the app's default list; the order is the bar's order.
     */
    val bottomBar: Flow<List<String>> = context.dataStore.data.map { stored ->
        stored[Keys.BOTTOM_BAR]
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            .orEmpty()
    }

    suspend fun setBottomBar(keys: List<String>) {
        context.dataStore.edit { it[Keys.BOTTOM_BAR] = keys.joinToString(",") }
    }

    /* ------------------------------------------------------------------ sync */

    val sync: Flow<SyncSettings> = context.dataStore.data.map { stored ->
        SyncSettings(
            url = stored[Keys.SYNC_URL].orEmpty(),
            anonKey = stored[Keys.SYNC_ANON_KEY].orEmpty(),
            accessToken = stored[Keys.SYNC_ACCESS].orEmpty(),
            refreshToken = stored[Keys.SYNC_REFRESH].orEmpty(),
            expiresAtMs = stored[Keys.SYNC_EXPIRES] ?: 0L,
            email = stored[Keys.SYNC_EMAIL].orEmpty(),
            userId = stored[Keys.SYNC_USER].orEmpty(),
            shopId = stored[Keys.SYNC_SHOP].orEmpty(),
            cursor = stored[Keys.SYNC_CURSOR].orEmpty(),
            lastSyncAt = stored[Keys.SYNC_LAST].orEmpty(),
            deviceIndex = stored[Keys.SYNC_DEVICE] ?: 0,
            isOwner = stored[Keys.SYNC_OWNER] == "1",
        )
    }

    suspend fun syncSnapshot(): SyncSettings = sync.first()

    suspend fun setSyncConnection(url: String, anonKey: String) {
        context.dataStore.edit {
            it[Keys.SYNC_URL] = url.trim().trimEnd('/')
            it[Keys.SYNC_ANON_KEY] = anonKey.trim()
        }
    }

    suspend fun setSyncSession(access: String, refresh: String, expiresAtMs: Long, userId: String, email: String) {
        context.dataStore.edit {
            it[Keys.SYNC_ACCESS] = access
            it[Keys.SYNC_REFRESH] = refresh
            it[Keys.SYNC_EXPIRES] = expiresAtMs
            it[Keys.SYNC_USER] = userId
            it[Keys.SYNC_EMAIL] = email
        }
    }

    suspend fun setSyncShop(shopId: String, deviceIndex: Int, owner: Boolean) {
        context.dataStore.edit {
            it[Keys.SYNC_SHOP] = shopId
            it[Keys.SYNC_DEVICE] = deviceIndex
            it[Keys.SYNC_OWNER] = if (owner) "1" else "0"
        }
    }

    suspend fun setSyncCursor(cursor: String, lastSyncAt: String) {
        context.dataStore.edit {
            it[Keys.SYNC_CURSOR] = cursor
            it[Keys.SYNC_LAST] = lastSyncAt
        }
    }

    /** Signing out forgets the session but keeps the server address and the shop. */
    suspend fun clearSyncSession() {
        context.dataStore.edit {
            it.remove(Keys.SYNC_ACCESS)
            it.remove(Keys.SYNC_REFRESH)
            it.remove(Keys.SYNC_EXPIRES)
            it.remove(Keys.SYNC_USER)
            it.remove(Keys.SYNC_EMAIL)
        }
    }

    suspend fun forgetSyncShop() {
        context.dataStore.edit {
            it.remove(Keys.SYNC_SHOP)
            it.remove(Keys.SYNC_CURSOR)
            it.remove(Keys.SYNC_LAST)
            it.remove(Keys.SYNC_DEVICE)
        }
    }
}

/** What this phone knows about the shared shop, kept out of the database on purpose. */
data class SyncSettings(
    val url: String = "",
    val anonKey: String = "",
    val accessToken: String = "",
    val refreshToken: String = "",
    val expiresAtMs: Long = 0,
    val email: String = "",
    val userId: String = "",
    val shopId: String = "",
    val cursor: String = "",
    val lastSyncAt: String = "",
    val deviceIndex: Int = 0,
    /** True only on the phone that created the shop; it alone may wipe or restore. */
    val isOwner: Boolean = false,
) {
    val configured: Boolean get() = url.isNotBlank() && anonKey.isNotBlank()
    val signedIn: Boolean get() = accessToken.isNotBlank() && userId.isNotBlank()
    val joined: Boolean get() = signedIn && shopId.isNotBlank()
}
