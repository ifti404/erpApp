package com.cashbook.android.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.cashbook.android.domain.PotRole
import com.cashbook.android.ui.components.EntrySheet
import com.cashbook.android.ui.components.SettingsSheet
import com.cashbook.android.ui.home.HomeScreen
import com.cashbook.android.ui.ledger.LedgerScreen
import com.cashbook.android.ui.navigation.Tab
import com.cashbook.android.ui.savings.SavingsScreen
import com.cashbook.android.ui.theme.ThemeMode

@Composable
fun AppRoot(
    state: UiState,
    viewModel: CashbookViewModel,
    theme: ThemeMode,
    onTheme: (ThemeMode) -> Unit,
) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route.orEmpty()
    val snackbar = remember { SnackbarHostState() }
    var settingsOpen by remember { mutableStateOf(false) }

    LaunchedEffect(state.undo?.id) {
        val undo = state.undo ?: return@LaunchedEffect
        val result = snackbar.showSnackbar(
            message = undo.message,
            actionLabel = "Undo",
            duration = SnackbarDuration.Short,
        )
        if (result == SnackbarResult.ActionPerformed) viewModel.undoLast() else viewModel.dismissUndo()
    }

    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(it) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                Tab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = route == tab.route,
                        onClick = {
                            nav.navigate(tab.route) {
                                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
        floatingActionButton = {
            if (route == Tab.HOME.route || route == Tab.LEDGER.route) {
                FloatingActionButton(onClick = {
                    if (state.pots.any { it.role == PotRole.WALLET }) {
                        viewModel.openEntry()
                    } else {
                        settingsOpen = true
                    }
                }) {
                    Icon(Icons.Filled.Add, contentDescription = "Add")
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            NavHost(navController = nav, startDestination = Tab.HOME.route) {
                composable(Tab.HOME.route) {
                    HomeScreen(
                        state = state,
                        viewModel = viewModel,
                        onSettings = { settingsOpen = true },
                    )
                }
                composable(Tab.SAVINGS.route) { SavingsScreen(state, viewModel) }
                composable(Tab.LEDGER.route) { LedgerScreen(state, viewModel) }
            }
        }
    }

    if (state.sheet != null) {
        EntrySheet(state, viewModel)
    }
    if (settingsOpen) {
        SettingsSheet(state, theme, onTheme, viewModel) { settingsOpen = false }
    }
}
