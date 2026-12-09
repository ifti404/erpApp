package com.gammaerp.android.ui

import androidx.compose.runtime.staticCompositionLocalOf
import com.gammaerp.android.data.ThemeMode
import com.gammaerp.android.data.ColorPalette

/**
 * App-wide actions every top bar needs (profile, search, settings, theme).
 * Held in a composition local so screens do not thread callbacks through.
 */
data class AppChrome(
    val userName: String = "",
    val shopName: String = "",
    val profilePhoto: String = "",
    val dataWarning: String? = null,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val colorPalette: ColorPalette = ColorPalette.TEAL,
    val vibrationEnabled: Boolean = true,
    /** Destination keys in the bottom bar; empty means the default list. */
    val bottomBarKeys: List<String> = emptyList(),
    // Shared-shop sync, surfaced in every top bar next to the balance.
    val syncJoined: Boolean = false,
    val syncPending: Int = 0,
    val syncBusy: Boolean = false,
    val syncMessage: String? = null,
    /** Bumped after any local write or sync, so open screens reload themselves. */
    val dataRevision: Int = 0,
    /** When the last automatic backup was written, 0 if never. */
    val lastBackupAt: Long = 0L,
    /** False until the one-time navigation hint is dismissed. */
    val hintSeen: Boolean = true,
    val onDismissHint: () -> Unit = {},
    val onThemeMode: (ThemeMode) -> Unit = {},
    val onColorPalette: (ColorPalette) -> Unit = {},
    val onVibrationEnabled: (Boolean) -> Unit = {},
    val onBottomBarChange: (List<String>) -> Unit = {},
    val onSyncNow: () -> Unit = {},
    val onClearSyncMessage: () -> Unit = {},
    val onOpenSync: () -> Unit = {},
    val onOpenBackup: () -> Unit = {},
    val onOpenProfile: () -> Unit = {},
    val onOpenSearch: () -> Unit = {},
    val onOpenCustomer: (Int) -> Unit = {},
    val onOpenSupplier: (Int) -> Unit = {},
    val onOpenProducts: () -> Unit = {},
    val onOpenSalesSearch: (String) -> Unit = {},
    val onOpenPurchases: () -> Unit = {},
    val onOpenExpenses: () -> Unit = {},
    val onOpenLedger: () -> Unit = {},
)

val LocalAppChrome = staticCompositionLocalOf { AppChrome() }
