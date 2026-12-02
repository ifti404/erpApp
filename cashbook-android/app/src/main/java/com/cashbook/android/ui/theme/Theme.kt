package com.cashbook.android.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val LightScheme = lightColorScheme(
    primary = Indigo,
    onPrimary = Color.White,
    primaryContainer = IndigoContainerLight,
    onPrimaryContainer = IndigoOnContainerLight,
    background = Color(0xFFF8F8FB),
    onBackground = Color(0xFF121318),
    surface = Color.White,
    onSurface = Color(0xFF121318),
    surfaceVariant = Color(0xFFEDEEF4),
    onSurfaceVariant = Color(0xFF5C6070),
    outline = Color(0xFFDCDEE8),
    outlineVariant = Color(0xFFECEDF3),
    error = RedError,
    onError = Color.White,
)

private val DarkScheme = darkColorScheme(
    primary = IndigoLight,
    onPrimary = Color(0xFF171B4E),
    primaryContainer = IndigoContainerDark,
    onPrimaryContainer = IndigoOnContainerDark,
    background = Color(0xFF0E0F13),
    onBackground = Color(0xFFE8E9EF),
    surface = Color(0xFF16171C),
    onSurface = Color(0xFFE8E9EF),
    surfaceVariant = Color(0xFF23252C),
    onSurfaceVariant = Color(0xFFA2A5B2),
    outline = Color(0xFF2E3038),
    outlineVariant = Color(0xFF202128),
    error = RedErrorDark,
    onError = Color(0xFF690005),
)

private val AmoledScheme = darkColorScheme(
    primary = IndigoLight,
    onPrimary = Color(0xFF171B4E),
    primaryContainer = IndigoContainerDark,
    onPrimaryContainer = IndigoOnContainerDark,
    background = Color.Black,
    onBackground = Color(0xFFECEDF2),
    surface = Color(0xFF0A0A0C),
    onSurface = Color(0xFFECEDF2),
    surfaceVariant = Color(0xFF141519),
    onSurfaceVariant = Color(0xFF9497A4),
    outline = Color(0xFF202127),
    outlineVariant = Color(0xFF16171B),
    error = RedErrorDark,
    onError = Color(0xFF690005),
)

@Composable
fun CashbookTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val scheme = when (mode) {
        ThemeMode.LIGHT -> LightScheme
        ThemeMode.DARK -> DarkScheme
        ThemeMode.AMOLED -> AmoledScheme
    }
    val dark = mode != ThemeMode.LIGHT
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
