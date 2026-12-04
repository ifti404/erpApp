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
    val onThemeMode: (ThemeMode) -> Unit = {},
    val onColorPalette: (ColorPalette) -> Unit = {},
    val onVibrationEnabled: (Boolean) -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    val onOpenBackup: () -> Unit = {},
    val onOpenExpenses: () -> Unit = {},
    val onOpenTransfers: () -> Unit = {},
    val onOpenProfile: () -> Unit = {},
    val onOpenActivity: () -> Unit = {},
    val onOpenSearch: () -> Unit = {},
    val onOpenCustomer: (Int) -> Unit = {},
    val onOpenSupplier: (Int) -> Unit = {},
    val onOpenProducts: () -> Unit = {},
    val onOpenSalesSearch: (String) -> Unit = {},
)

val LocalAppChrome = staticCompositionLocalOf { AppChrome() }
