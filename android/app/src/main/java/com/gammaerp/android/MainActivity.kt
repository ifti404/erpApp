package com.gammaerp.android

import android.app.Activity
import android.app.KeyguardManager
import android.os.Build
import android.os.Bundle
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gammaerp.android.data.ThemeMode
import com.gammaerp.android.ui.AppRoot
import com.gammaerp.android.ui.AppViewModel
import com.gammaerp.android.ui.theme.GammaErpTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        applyHighestRefreshRate()
        setContent {
            val viewModel: AppViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val dark = when (state.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK, ThemeMode.BLACK -> true
            }
            val amoled = state.themeMode == ThemeMode.BLACK
            // Status/navigation bar icons must follow the app theme, which can
            // differ from the system's dark-mode setting.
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
            var unlocked by remember(state.lockEnabled) { mutableStateOf(!state.lockEnabled) }
            var prompting by remember { mutableStateOf(false) }
            val context = LocalContext.current
            val keyguard = remember { context.getSystemService(KeyguardManager::class.java) }
            val prompt = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                prompting = false
                if (result.resultCode == Activity.RESULT_OK) unlocked = true
            }
            // Leaving the app re-locks it, but opening the system prompt must not.
            LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
                if (state.lockEnabled && !prompting) unlocked = false
            }
            GammaErpTheme(darkTheme = dark, amoled = amoled, palette = state.colorPalette) {
                if (state.lockEnabled && !unlocked) {
                    LockGate(
                        onUnlock = {
                            val intent = keyguard?.createConfirmDeviceCredentialIntent(
                                "GammaERP locked",
                                "Unlock with your phone screen lock",
                            )
                            if (intent == null) {
                                unlocked = true
                            } else {
                                prompting = true
                                prompt.launch(intent)
                            }
                        },
                    )
                } else {
                    AppRoot(state = state, viewModel = viewModel)
                }
            }
        }
    }

    /**
     * Phones ship with 90/120/144 Hz panels but often default to 60 Hz for apps.
     * Ask the display for its fastest mode so scrolling and the Compose UI run at
     * the panel's native refresh rate.
     */
    private fun applyHighestRefreshRate() {
        val display: Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay
        }
        val modes = display?.supportedModes ?: return
        val best = modes.filter { it.refreshRate > 0f }.maxByOrNull { it.refreshRate } ?: return
        val current = window.attributes
        if (current.preferredDisplayModeId == best.modeId) return
        window.attributes = current.apply { preferredDisplayModeId = best.modeId }
    }
}

@Composable
private fun LockGate(onUnlock: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("GammaERP", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Your shop is locked. Unlock with this phone's screen lock.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(onClick = onUnlock) { Text("Unlock") }
        }
    }
}
