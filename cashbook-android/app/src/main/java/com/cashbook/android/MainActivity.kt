package com.cashbook.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cashbook.android.data.ThemeStore
import com.cashbook.android.ui.AppRoot
import com.cashbook.android.ui.CashbookViewModel
import com.cashbook.android.ui.theme.CashbookTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: CashbookViewModel = hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()
            val store = remember { ThemeStore(applicationContext) }
            var mode by remember { mutableStateOf(store.load()) }
            CashbookTheme(mode) {
                AppRoot(
                    state = state,
                    viewModel = viewModel,
                    theme = mode,
                    onTheme = { chosen ->
                        store.save(chosen)
                        mode = chosen
                    },
                )
            }
        }
    }
}
